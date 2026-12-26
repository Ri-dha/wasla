-- V029: a notice for each thing that happens (THE-22 N-02, PRD N1, FR-13, FR-14, FR-30, NFR-03).
--
-- As with the thread's system lines (V027), the database writes the notice with the change it
-- tells of, in the same transaction, from what the row says. The trigger functions run as the
-- table owner; nobody else may call the functions that write. The person who made the move gets
-- no notice of it.
--
-- Kinds, who is told, and the facts in params (campaignTitle on all but the account kinds):
--   application_received      brand     actorName
--   application_shortlisted, application_accepted, application_rejected
--                             creator   actorName
--   invitation_received       creator   actorName
--   invitation_accepted, invitation_declined
--                             brand     actorName
--   terms_changed, terms_accepted, terms_locked
--                             the other side (both when nobody did it)   actorName, detail (version)
--   deliverable_submitted     brand     actorName, detail (title)
--   deliverable_approved, changes_requested
--                             creator   actorName, detail (title)
--   payment_marked_paid       creator   actorName, amount, sequence, markedAt
--   payment_unmarked          creator   actorName, amount, sequence
--   payment_not_received, payment_confirmed
--                             brand     actorName, amount, sequence
--   payment_auto_confirmed    brand     amount, sequence
--   deal_cancelled            the other side   actorName
--   deal_completed            both
--   message_received          the other side   actorName, count, detail (the newest message, 140 characters)
--   account_approved          the user
--   account_rejected          the user  detail (the reviewer's note)
--   account_to_review         every admin   actorName

create function app.notify(recipient uuid, notice_kind text, facts jsonb, campaign uuid default null,
        application uuid default null, deal uuid default null, payment uuid default null,
        deliverable uuid default null) returns void
    language plpgsql
as $$
begin
    if recipient is null or (not app.is_system() and recipient = app.current_user_id()) then
        return;
    end if;
    insert into notifications (user_id, kind, params, campaign_id, application_id, deal_id, payment_id, deliverable_id, email_state)
    values (recipient, notice_kind, jsonb_strip_nulls(facts), campaign, application, deal, payment, deliverable,
            -- The account mailer already sends these two.
            case when notice_kind in ('account_approved', 'account_rejected') then 'NONE' else 'PENDING' end);
end
$$;

revoke all on function app.notify(uuid, text, jsonb, uuid, uuid, uuid, uuid, uuid) from public;

-- recipients: BRAND, CREATOR, BOTH, or OTHER for the side that did not act (both when actor is null).
create function app.deal_notice(target uuid, notice_kind text, actor text, recipients text, facts jsonb,
        payment uuid default null, deliverable uuid default null) returns void
    language plpgsql
as $$
declare
    d deals%rowtype;
    brand_user uuid;
    brand_name text;
    creator_user uuid;
    creator_name text;
    base jsonb;
    application uuid;
begin
    select * into d from deals where id = target;
    if not found then
        return;
    end if;
    select b.user_id, b.name into brand_user, brand_name from brand_profiles b where b.id = d.brand_profile_id;
    select p.user_id, p.display_name into creator_user, creator_name from creator_profiles p where p.id = d.creator_profile_id;
    base := facts || jsonb_build_object(
        'campaignTitle', (select c.title from campaigns c where c.id = d.campaign_id),
        'actorName', case actor when 'BRAND' then brand_name when 'CREATOR' then creator_name end);
    if notice_kind in ('application_accepted', 'invitation_accepted') then
        application := d.application_id;
    end if;
    if recipients in ('BRAND', 'BOTH') or (recipients = 'OTHER' and actor is distinct from 'BRAND') then
        perform app.notify(brand_user, notice_kind, base, d.campaign_id, application, d.id, payment, deliverable);
    end if;
    if recipients in ('CREATOR', 'BOTH') or (recipients = 'OTHER' and actor is distinct from 'CREATOR') then
        perform app.notify(creator_user, notice_kind, base, d.campaign_id, application, d.id, payment, deliverable);
    end if;
end
$$;

revoke all on function app.deal_notice(uuid, text, text, text, jsonb, uuid, uuid) from public;

-- The side of a deal the signed-in user is on; null for system code and anyone else.
create function app.acting_party(brand_profile uuid, creator_profile uuid) returns text
    language sql stable
as $$
    select case when app.is_system() then null
                when app.owns_brand_profile(brand_profile) then 'BRAND'
                when app.owns_creator_profile(creator_profile) then 'CREATOR' end
$$;

-- Applications and invitations. An acceptance is told by the deal it opens, below.
create function app.notices_of_application() returns trigger
    language plpgsql security definer
    set search_path = public, pg_temp
as $$
declare
    c campaigns%rowtype;
    brand_user uuid;
    brand_name text;
    creator_user uuid;
    creator_name text;
    to_brand jsonb;
    to_creator jsonb;
begin
    select * into c from campaigns where id = new.campaign_id;
    select b.user_id, b.name into brand_user, brand_name from brand_profiles b where b.id = c.brand_profile_id;
    select p.user_id, p.display_name into creator_user, creator_name from creator_profiles p where p.id = new.creator_profile_id;
    to_brand := jsonb_build_object('campaignTitle', c.title, 'actorName', creator_name);
    to_creator := jsonb_build_object('campaignTitle', c.title, 'actorName', brand_name);

    if tg_op = 'INSERT' or (old.state in ('WITHDRAWN', 'DECLINED') and new.state = 'APPLIED') then
        if new.state = 'APPLIED' then
            perform app.notify(brand_user, 'application_received', to_brand, c.id, new.id);
        elsif new.state = 'INVITED' then
            perform app.notify(creator_user, 'invitation_received', to_creator, c.id, new.id);
        end if;
    elsif old.state = 'APPLIED' and new.state = 'SHORTLISTED' then
        perform app.notify(creator_user, 'application_shortlisted', to_creator, c.id, new.id);
    elsif old.state in ('APPLIED', 'SHORTLISTED') and new.state = 'REJECTED' then
        perform app.notify(creator_user, 'application_rejected', to_creator, c.id, new.id);
    elsif old.state = 'INVITED' and new.state = 'DECLINED' then
        perform app.notify(brand_user, 'invitation_declined', to_brand, c.id, new.id);
    end if;
    return null;
end
$$;

create trigger applications_notices
    after insert or update on applications
    for each row execute function app.notices_of_application();

-- A deal opened by system code is a backfill of an old acceptance: nobody is told again.
create function app.notices_of_new_deal() returns trigger
    language plpgsql security definer
    set search_path = public, pg_temp
as $$
begin
    if app.is_system() then
        return null;
    end if;
    if (select a.origin from applications a where a.id = new.application_id) = 'INVITATION' then
        perform app.deal_notice(new.id, 'invitation_accepted', 'CREATOR', 'OTHER', '{}'::jsonb);
    else
        perform app.deal_notice(new.id, 'application_accepted', 'BRAND', 'OTHER', '{}'::jsonb);
    end if;
    return null;
end
$$;

create trigger deals_opening_notices
    after insert on deals
    for each row execute function app.notices_of_new_deal();

-- The acceptance that locks the terms is told as the lock, by the deal's trigger.
create function app.notices_of_terms() returns trigger
    language plpgsql security definer
    set search_path = public, pg_temp
as $$
declare
    facts constant jsonb := jsonb_build_object('detail', new.version::text);
begin
    if tg_op = 'INSERT' then
        if new.version > 1 then
            perform app.deal_notice(new.deal_id, 'terms_changed',
                case when new.edited_by in ('BRAND', 'CREATOR') then new.edited_by end, 'OTHER', facts);
        end if;
        return null;
    end if;
    if new.accepted_by_brand_at is not null and new.accepted_by_creator_at is not null then
        return null;
    end if;
    if old.accepted_by_brand_at is null and new.accepted_by_brand_at is not null then
        perform app.deal_notice(new.deal_id, 'terms_accepted', 'BRAND', 'OTHER', facts);
    elsif old.accepted_by_creator_at is null and new.accepted_by_creator_at is not null then
        perform app.deal_notice(new.deal_id, 'terms_accepted', 'CREATOR', 'OTHER', facts);
    end if;
    return null;
end
$$;

create trigger contract_terms_notices
    after insert or update on contract_terms
    for each row execute function app.notices_of_terms();

create function app.notices_of_deal() returns trigger
    language plpgsql security definer
    set search_path = public, pg_temp
as $$
declare
    actor constant text := app.acting_party(new.brand_profile_id, new.creator_profile_id);
begin
    if old.state = 'NEGOTIATING' and new.state = 'ACTIVE' then
        perform app.deal_notice(new.id, 'terms_locked', actor, 'OTHER', jsonb_build_object('detail', new.locked_version::text));
    elsif new.state = 'CANCELLED' then
        perform app.deal_notice(new.id, 'deal_cancelled', actor, 'OTHER', '{}'::jsonb);
    elsif new.state = 'COMPLETED' then
        perform app.deal_notice(new.id, 'deal_completed', null, 'BOTH', '{}'::jsonb);
    end if;
    return null;
end
$$;

create trigger deals_notices
    after update on deals
    for each row when (old.state is distinct from new.state)
    execute function app.notices_of_deal();

create function app.notices_of_deliverable() returns trigger
    language plpgsql security definer
    set search_path = public, pg_temp
as $$
declare
    facts constant jsonb := jsonb_build_object('detail', new.title);
begin
    if new.state = 'SUBMITTED' and new.submitted_at is distinct from old.submitted_at then
        perform app.deal_notice(new.deal_id, 'deliverable_submitted', 'CREATOR', 'OTHER', facts, null, new.id);
    elsif old.state = 'SUBMITTED' and new.state = 'APPROVED' then
        perform app.deal_notice(new.deal_id, 'deliverable_approved', 'BRAND', 'OTHER', facts, null, new.id);
    elsif old.state = 'SUBMITTED' and new.state = 'CHANGES_REQUESTED' then
        perform app.deal_notice(new.deal_id, 'changes_requested', 'BRAND', 'OTHER', facts, null, new.id);
    end if;
    return null;
end
$$;

create trigger deliverables_notices
    after update on deliverables
    for each row execute function app.notices_of_deliverable();

-- The same reading of a payment's moves as its system lines (V027).
create function app.notices_of_payment() returns trigger
    language plpgsql security definer
    set search_path = public, pg_temp
as $$
declare
    facts constant jsonb := jsonb_build_object('amount', new.amount, 'sequence', new.sequence);
begin
    if old.state = 'PENDING' and new.state = 'MARKED_PAID' then
        perform app.deal_notice(new.deal_id, 'payment_marked_paid', 'BRAND', 'OTHER',
            facts || jsonb_build_object('markedAt', new.marked_paid_at), new.id);
    elsif old.state = 'MARKED_PAID' and new.state = 'PENDING' then
        if new.not_received_note is not null then
            perform app.deal_notice(new.deal_id, 'payment_not_received', 'CREATOR', 'OTHER', facts, new.id);
        else
            perform app.deal_notice(new.deal_id, 'payment_unmarked', 'BRAND', 'OTHER', facts, new.id);
        end if;
    elsif old.state = 'MARKED_PAID' and new.state = 'CONFIRMED' then
        if app.is_system() then
            perform app.deal_notice(new.deal_id, 'payment_auto_confirmed', null, 'BRAND', facts, new.id);
        else
            perform app.deal_notice(new.deal_id, 'payment_confirmed', 'CREATOR', 'OTHER', facts, new.id);
        end if;
    end if;
    return null;
end
$$;

create trigger payments_notices
    after update on payments
    for each row execute function app.notices_of_payment();

-- One notice per thread and reader while it is unread: a new message updates it in place.
-- Every writer holds the deal's row lock, so two messages never race for the same notice.
create function app.notices_of_message() returns trigger
    language plpgsql security definer
    set search_path = public, pg_temp
as $$
declare
    d deals%rowtype;
    recipient uuid;
    actor_name text;
begin
    if new.kind <> 'USER' then
        return null;
    end if;
    select * into d from deals where id = new.deal_id;
    if new.author_party = 'BRAND' then
        select p.user_id into recipient from creator_profiles p where p.id = d.creator_profile_id;
        select b.name into actor_name from brand_profiles b where b.id = d.brand_profile_id;
    else
        select b.user_id into recipient from brand_profiles b where b.id = d.brand_profile_id;
        select p.display_name into actor_name from creator_profiles p where p.id = d.creator_profile_id;
    end if;
    if recipient is null or recipient = new.author_user_id then
        return null;
    end if;
    insert into notifications (user_id, kind, params, campaign_id, deal_id)
    values (recipient, 'message_received',
            jsonb_strip_nulls(jsonb_build_object(
                'campaignTitle', (select c.title from campaigns c where c.id = d.campaign_id),
                'actorName', actor_name,
                'count', 1,
                'detail', nullif(left(btrim(regexp_replace(new.body, '\s+', ' ', 'g')), 140), ''))),
            d.campaign_id, d.id)
    on conflict (user_id, deal_id) where kind = 'message_received' and read_at is null
    do update set params = excluded.params
                      || jsonb_build_object('count', coalesce((notifications.params ->> 'count')::integer, 1) + 1),
                  event_at = excluded.event_at,
                  updated_at = excluded.event_at;
    return null;
end
$$;

create trigger messages_notices
    after insert on messages
    for each row execute function app.notices_of_message();

-- Opening a thread reads its notice too.
create function app.read_thread_notice() returns trigger
    language plpgsql security definer
    set search_path = public, pg_temp
as $$
begin
    update notifications set read_at = clock_timestamp(), updated_at = clock_timestamp()
    where user_id = new.user_id and deal_id = new.deal_id and kind = 'message_received' and read_at is null;
    return null;
end
$$;

create trigger deal_read_marks_read_notice
    after insert or update on deal_read_marks
    for each row execute function app.read_thread_notice();

-- A document to review tells every admin; its decision tells the user.
create function app.notices_of_account_document() returns trigger
    language plpgsql security definer
    set search_path = public, pg_temp
as $$
begin
    if tg_op = 'INSERT' then
        if new.decision = 'PENDING' then
            perform app.notify(a.id, 'account_to_review',
                    jsonb_build_object('actorName', (select u.display_name from users u where u.id = new.user_id)))
            from users a where a.role = 'ADMIN' and a.status = 'ACTIVE';
        end if;
    elsif old.decision = 'PENDING' and new.decision = 'APPROVED' then
        perform app.notify(new.user_id, 'account_approved', '{}'::jsonb);
    elsif old.decision = 'PENDING' and new.decision = 'REJECTED' then
        perform app.notify(new.user_id, 'account_rejected', jsonb_build_object('detail', new.note));
    end if;
    return null;
end
$$;

create trigger account_documents_notices
    after insert or update on account_documents
    for each row execute function app.notices_of_account_document();
