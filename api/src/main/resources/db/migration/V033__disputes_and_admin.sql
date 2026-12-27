-- V033: disputes and the admin's actions (THE-23 D-07, AD-04, AD-06, PRD D7, AD2, FR-03, FR-09, FR-24, NFR-03).
--
-- Either side of a running deal raises a dispute; the side that raised it may take it back; an
-- admin settles it: back to work, completed or cancelled, with a note both sides read. Each
-- dispute is a row of deal_disputes, and the dispute columns of deals (V017) stay the summary of
-- the one that is open. The three moves are made only by the functions below, which run as the
-- table owner and check who calls them: the guard of deals keeps refusing them to the API's role.
--
-- While a deal is disputed its terms, deliverables and payments do not move (their guards already
-- need an active or in-review deal); the thread stays open to its two sides.

create table deal_disputes (
    id           uuid primary key default gen_random_uuid(),
    deal_id      uuid        not null references deals (id) on delete cascade,
    raised_by    uuid        not null references users (id) on delete cascade,
    raised_party text        not null check (raised_party in ('BRAND', 'CREATOR')),
    reason       text        not null check (length(reason) between 20 and 1000),
    state_before text        not null check (state_before in ('ACTIVE', 'IN_REVIEW')),
    raised_at    timestamptz not null,
    -- WITHDRAWN: taken back by the side that raised it. The others are the admin's.
    outcome      text        check (outcome in ('RETURN_TO_ACTIVE', 'COMPLETE', 'CANCEL', 'WITHDRAWN')),
    note         text        check (note is null or length(note) between 1 and 1000),
    settled_by   uuid        references users (id) on delete set null,
    settled_at   timestamptz,
    created_at   timestamptz not null default now(),
    updated_at   timestamptz not null default now(),
    constraint deal_disputes_settled_whole check ((outcome is null) = (settled_at is null)),
    constraint deal_disputes_admin_note check (outcome is null or outcome = 'WITHDRAWN' or note is not null)
);

create unique index deal_disputes_open_key on deal_disputes (deal_id) where outcome is null;
create index deal_disputes_deal_idx on deal_disputes (deal_id, raised_at desc);

alter table deal_disputes enable row level security;

-- The subquery on deals runs under its policies: whoever reads the deal reads its disputes.
create policy deal_disputes_select on deal_disputes for select
    using (exists (select 1 from deals d where d.id = deal_id));
create policy deal_disputes_insert on deal_disputes for insert
    with check (app.is_system());
create policy deal_disputes_update on deal_disputes for update
    using (app.is_system()) with check (app.is_system());

revoke delete on deal_disputes from ${app_role};

alter table deals
    -- When the deal last went back to work from a dispute: the clock that confirms a marked payment starts again here.
    add column work_resumed_at timestamptz;

alter table payments
    -- Set when a dispute is settled as completed or cancelled before this payment was confirmed.
    add column closed_by_admin_at timestamptz;

alter table campaigns
    -- What the admin who closed the campaign wrote to its brand.
    add column closing_note text check (closing_note is null or length(closing_note) between 1 and 1000);

-- As V023, plus: the dispute moves, which only the functions below make.
create or replace function app.guard_deal_update() returns trigger
    language plpgsql
as $$
declare
    changed jsonb;
    waiting boolean;
begin
    if new.campaign_id is distinct from old.campaign_id
        or new.brand_profile_id is distinct from old.brand_profile_id
        or new.creator_profile_id is distinct from old.creator_profile_id
        or new.application_id is distinct from old.application_id then
        raise exception 'a deal''s campaign, brand, creator and application cannot change' using errcode = '42501';
    end if;
    -- Inside app.raise_dispute, app.withdraw_dispute and app.settle_dispute the current user is the table owner.
    if current_user <> '${app_role}' and (old.state = 'DISPUTED' or new.state = 'DISPUTED') then
        return new;
    end if;
    if new.state = 'COMPLETED' and old.state <> 'COMPLETED' then
        if not app.is_system() then
            raise exception 'only the system completes a deal' using errcode = '42501';
        end if;
        if old.state <> 'ACTIVE' or new.completed_at is null then
            raise exception 'a deal completes from active, with its completion time' using errcode = '23514';
        end if;
    end if;
    if app.is_system() then
        return new;
    end if;
    if not app.is_deal_party(old.brand_profile_id, old.creator_profile_id) then
        raise exception 'only its brand or its creator may change a deal' using errcode = '42501';
    end if;
    select coalesce(jsonb_object_agg(n.key, n.value), '{}'::jsonb) into changed
    from jsonb_each(to_jsonb(new)) n
    where n.key <> 'updated_at' and n.value is distinct from to_jsonb(old) -> n.key;

    if old.state in ('ACTIVE', 'IN_REVIEW') and new.state in ('ACTIVE', 'IN_REVIEW') then
        if changed - 'state' - 'revisions_used' <> '{}'::jsonb then
            raise exception 'a running deal changes only between active and in review, and in its revisions used' using errcode = '42501';
        end if;
        if new.revisions_used <> old.revisions_used then
            if new.revisions_used <> old.revisions_used + 1 or old.state <> 'IN_REVIEW'
                or not app.owns_brand_profile(old.brand_profile_id) then
                raise exception 'only the brand uses a revision, one at a time, while the deal is in review' using errcode = '42501';
            end if;
            if new.revisions_used > (select t.revisions from contract_terms t
                                     where t.deal_id = new.id and t.version = new.locked_version) then
                raise exception 'the agreed revisions are used up' using errcode = '23514';
            end if;
        end if;
        if new.state <> old.state then
            select exists (select 1 from deliverables d where d.deal_id = new.id and d.state = 'SUBMITTED') into waiting;
            if waiting <> (new.state = 'IN_REVIEW') then
                raise exception 'a deal is in review exactly while a deliverable waits for the brand' using errcode = '23514';
            end if;
        end if;
    elsif new.state = old.state then
        if old.state <> 'NEGOTIATING' or changed - 'current_version' <> '{}'::jsonb
            or new.current_version not in (old.current_version, old.current_version + 1) then
            raise exception 'a party changes only the terms version of a deal, while it is negotiating' using errcode = '42501';
        end if;
    elsif old.state = 'NEGOTIATING' and new.state = 'CANCELLED' then
        if changed - 'state' - 'cancelled_at' <> '{}'::jsonb or new.cancelled_at is null then
            raise exception 'cancelling changes nothing but the state and its time' using errcode = '42501';
        end if;
    elsif old.state = 'NEGOTIATING' and new.state = 'ACTIVE' then
        if changed - 'state' - 'started_at' - 'locked_version' <> '{}'::jsonb
            or new.started_at is null or new.locked_version is null then
            raise exception 'a deal starts with its locked terms version and its start time, nothing else' using errcode = '42501';
        end if;
    else
        raise exception 'a party cannot move a deal from % to %', old.state, new.state using errcode = '23514';
    end if;
    return new;
end
$$;

-- As V023, plus: a payment closed at a settlement never changes again, for system code too, and
-- only the settlement closes one.
create or replace function app.guard_payment_update() returns trigger
    language plpgsql
as $$
declare
    deal deals%rowtype;
    changed jsonb;
begin
    if new.deal_id is distinct from old.deal_id or new.sequence is distinct from old.sequence
        or new.amount is distinct from old.amount or new.currency is distinct from old.currency
        or new.due_date is distinct from old.due_date or new.due_trigger is distinct from old.due_trigger then
        raise exception 'what a payment asks for cannot change' using errcode = '42501';
    end if;
    if old.state = 'CONFIRMED' then
        raise exception 'a confirmed payment never changes' using errcode = '23514';
    end if;
    if old.closed_by_admin_at is not null then
        raise exception 'a payment closed when its dispute was settled never changes' using errcode = '23514';
    end if;
    if new.closed_by_admin_at is not null then
        -- Inside app.settle_dispute the current user is the table owner.
        if current_user = '${app_role}' then
            raise exception 'only the settlement of a dispute closes a payment' using errcode = '42501';
        end if;
        return new;
    end if;
    if app.is_system() then
        return new;
    end if;
    select * into deal from deals d where d.id = old.deal_id;
    if not found or deal.state not in ('ACTIVE', 'IN_REVIEW') then
        raise exception 'a payment moves only while its deal is active or in review' using errcode = '23514';
    end if;
    select coalesce(jsonb_object_agg(n.key, n.value), '{}'::jsonb) into changed
    from jsonb_each(to_jsonb(new)) n
    where n.key <> 'updated_at' and n.value is distinct from to_jsonb(old) -> n.key;

    if app.owns_brand_profile(deal.brand_profile_id) then
        if old.state = 'PENDING' and new.state = 'MARKED_PAID' then
            if changed - 'state' - 'reference' - 'receipt_file_id' - 'marked_paid_at' - 'not_received_note' <> '{}'::jsonb then
                raise exception 'marking paid sets the reference, the receipt and the time, nothing else' using errcode = '42501';
            end if;
            if new.receipt_file_id is not null and not exists (
                select 1 from files f where f.id = new.receipt_file_id and f.owner_id = app.current_user_id()
                                        and f.purpose = 'PAYMENT_RECEIPT') then
                raise exception 'a receipt is a file its brand uploaded as a payment receipt' using errcode = '42501';
            end if;
        elsif old.state = 'MARKED_PAID' and new.state = 'PENDING' then
            if changed - 'state' - 'reference' - 'receipt_file_id' - 'marked_paid_at' <> '{}'::jsonb then
                raise exception 'taking a payment back clears the reference, the receipt and the time, nothing else' using errcode = '42501';
            end if;
        else
            raise exception 'a brand cannot move a payment from % to %', old.state, new.state using errcode = '23514';
        end if;
    elsif app.owns_creator_profile(deal.creator_profile_id) then
        if old.state = 'MARKED_PAID' and new.state = 'CONFIRMED' then
            if changed - 'state' - 'confirmed_at' <> '{}'::jsonb then
                raise exception 'confirming sets the time, nothing else' using errcode = '42501';
            end if;
        elsif old.state = 'MARKED_PAID' and new.state = 'PENDING' then
            if changed - 'state' - 'reference' - 'receipt_file_id' - 'marked_paid_at' - 'not_received_note' <> '{}'::jsonb
                or new.not_received_note is null then
                raise exception 'reporting a payment as not received sets the note, nothing else' using errcode = '42501';
            end if;
        else
            raise exception 'a creator cannot move a payment from % to %', old.state, new.state using errcode = '23514';
        end if;
    else
        raise exception 'only the deal''s brand or creator may change a payment' using errcode = '42501';
    end if;
    return new;
end
$$;

-- As V024, plus a disputed deal: its two sides keep writing while the admin reads.
drop policy messages_insert on messages;
create policy messages_insert on messages for insert
    with check (app.is_system()
        or (kind = 'USER' and author_user_id = app.current_user_id()
            and exists (select 1 from deals d where d.id = deal_id
                        and d.state in ('NEGOTIATING', 'ACTIVE', 'IN_REVIEW', 'DISPUTED')
                        and ((author_party = 'BRAND' and app.owns_brand_profile(d.brand_profile_id))
                             or (author_party = 'CREATOR' and app.owns_creator_profile(d.creator_profile_id))))));

-- As V027 and V029, but a move into or out of a dispute is told by the functions below, with the
-- facts only they have.
create or replace function app.system_lines_of_deal() returns trigger
    language plpgsql security definer
    set search_path = public, pg_temp
as $$
begin
    if old.state = 'DISPUTED' or new.state = 'DISPUTED' then
        return null;
    end if;
    if old.state = 'NEGOTIATING' and new.state = 'ACTIVE' then
        perform app.write_system_line(new.id, 'terms_locked', null, jsonb_build_object('version', new.locked_version));
    elsif new.state = 'CANCELLED' then
        perform app.write_system_line(new.id, 'deal_cancelled',
            case when app.is_system() then null
                 when app.owns_brand_profile(new.brand_profile_id) then 'BRAND'
                 when app.owns_creator_profile(new.creator_profile_id) then 'CREATOR' end,
            '{}'::jsonb);
    elsif new.state = 'COMPLETED' then
        perform app.write_system_line(new.id, 'deal_completed', null, '{}'::jsonb);
    end if;
    return null;
end
$$;

create or replace function app.notices_of_deal() returns trigger
    language plpgsql security definer
    set search_path = public, pg_temp
as $$
declare
    actor constant text := app.acting_party(new.brand_profile_id, new.creator_profile_id);
begin
    if old.state = 'DISPUTED' or new.state = 'DISPUTED' then
        return null;
    end if;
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

-- Tells every admin about a deal. forAdmin marks the notice as one that opens the admin's page.
create function app.deal_notice_to_admins(target uuid, notice_kind text, actor text) returns void
    language plpgsql
as $$
declare
    d deals%rowtype;
    facts jsonb;
begin
    select * into d from deals where id = target;
    facts := jsonb_build_object(
        'forAdmin', true,
        'campaignTitle', (select c.title from campaigns c where c.id = d.campaign_id),
        'actorName', case actor
            when 'BRAND' then (select b.name from brand_profiles b where b.id = d.brand_profile_id)
            when 'CREATOR' then (select p.display_name from creator_profiles p where p.id = d.creator_profile_id) end);
    perform app.notify(a.id, notice_kind, facts, d.campaign_id, null, d.id)
    from users a where a.role = 'ADMIN' and a.status = 'ACTIVE';
end
$$;

revoke all on function app.deal_notice_to_admins(uuid, text, text) from public;

-- FR-24: the deal's brand or creator, while it is active or in review. Answers the dispute's id,
-- or null when the deal is in no state to be disputed.
create function app.raise_dispute(target uuid, why text, at timestamptz) returns uuid
    language plpgsql security definer
    set search_path = public, pg_temp
as $$
declare
    d deals%rowtype;
    party text;
    dispute uuid;
begin
    select * into d from deals where id = target for update;
    if not found then
        return null;
    end if;
    party := app.acting_party(d.brand_profile_id, d.creator_profile_id);
    if party is null or not exists (select 1 from users u where u.id = app.current_user_id() and u.status = 'ACTIVE') then
        raise exception 'only the deal''s brand or creator raises a dispute' using errcode = '42501';
    end if;
    if d.state not in ('ACTIVE', 'IN_REVIEW') then
        return null;
    end if;
    insert into deal_disputes (deal_id, raised_by, raised_party, reason, state_before, raised_at)
    values (target, app.current_user_id(), party, why, d.state, at)
    returning id into dispute;
    update deals
    set state = 'DISPUTED', dispute_reason = why, dispute_raised_by = app.current_user_id(), dispute_raised_at = at,
        state_before_dispute = d.state, updated_at = at
    where id = target;
    perform app.write_system_line(target, 'dispute_raised', party, '{}'::jsonb);
    perform app.deal_notice(target, 'dispute_raised', party, 'OTHER', '{}'::jsonb);
    perform app.deal_notice_to_admins(target, 'dispute_raised', party);
    return dispute;
end
$$;

-- Only the user who raised the open dispute. The deal goes back to the state it had. Answers
-- false when the deal is not disputed.
create function app.withdraw_dispute(target uuid, at timestamptz) returns boolean
    language plpgsql security definer
    set search_path = public, pg_temp
as $$
declare
    d deals%rowtype;
    open_dispute deal_disputes%rowtype;
begin
    select * into d from deals where id = target for update;
    if not found or d.state <> 'DISPUTED' then
        return false;
    end if;
    select * into open_dispute from deal_disputes where deal_id = target and outcome is null;
    if not found then
        return false;
    end if;
    if open_dispute.raised_by is distinct from app.current_user_id() then
        raise exception 'only the side that raised a dispute takes it back' using errcode = '42501';
    end if;
    update deal_disputes set outcome = 'WITHDRAWN', settled_by = app.current_user_id(), settled_at = at, updated_at = at
    where id = open_dispute.id;
    update deals
    set state = open_dispute.state_before, dispute_reason = null, dispute_raised_by = null, dispute_raised_at = null,
        state_before_dispute = null, work_resumed_at = at, updated_at = at
    where id = target;
    perform app.write_system_line(target, 'dispute_withdrawn', open_dispute.raised_party, '{}'::jsonb);
    perform app.deal_notice(target, 'dispute_withdrawn', open_dispute.raised_party, 'OTHER', '{}'::jsonb);
    perform app.deal_notice_to_admins(target, 'dispute_withdrawn', open_dispute.raised_party);
    return true;
end
$$;

-- Only an admin. RETURN_TO_ACTIVE puts the deal back where it was. COMPLETE and CANCEL end it:
-- every payment not yet confirmed is closed as it stands. Answers false when the deal is not disputed.
create function app.settle_dispute(target uuid, decision text, admin_note text, at timestamptz) returns boolean
    language plpgsql security definer
    set search_path = public, pg_temp
as $$
declare
    d deals%rowtype;
    open_dispute deal_disputes%rowtype;
begin
    if not app.is_admin() then
        raise exception 'only an admin settles a dispute' using errcode = '42501';
    end if;
    if decision is null or decision not in ('RETURN_TO_ACTIVE', 'COMPLETE', 'CANCEL') then
        raise exception 'a dispute is settled as RETURN_TO_ACTIVE, COMPLETE or CANCEL' using errcode = '23514';
    end if;
    select * into d from deals where id = target for update;
    if not found or d.state <> 'DISPUTED' then
        return false;
    end if;
    select * into open_dispute from deal_disputes where deal_id = target and outcome is null;
    if not found then
        return false;
    end if;
    update deal_disputes
    set outcome = decision, note = admin_note, settled_by = app.current_user_id(), settled_at = at, updated_at = at
    where id = open_dispute.id;
    if decision <> 'RETURN_TO_ACTIVE' then
        update payments set closed_by_admin_at = at, updated_at = at
        where deal_id = target and state <> 'CONFIRMED';
    end if;
    update deals
    set state = case decision when 'COMPLETE' then 'COMPLETED' when 'CANCEL' then 'CANCELLED' else open_dispute.state_before end,
        completed_at = case when decision = 'COMPLETE' then at else completed_at end,
        cancelled_at = case when decision = 'CANCEL' then at else cancelled_at end,
        work_resumed_at = case when decision = 'RETURN_TO_ACTIVE' then at else work_resumed_at end,
        dispute_reason = null, dispute_raised_by = null, dispute_raised_at = null, state_before_dispute = null,
        updated_at = at
    where id = target;
    perform app.write_system_line(target, 'dispute_settled', null,
        jsonb_build_object('outcome', lower(decision), 'note', admin_note));
    perform app.deal_notice(target, 'dispute_settled', null, 'BOTH',
        jsonb_build_object('detail', lower(decision), 'note', admin_note));
    return true;
end
$$;

revoke all on function app.raise_dispute(uuid, text, timestamptz), app.withdraw_dispute(uuid, timestamptz),
    app.settle_dispute(uuid, text, text, timestamptz) from public;
grant execute on function app.raise_dispute(uuid, text, timestamptz), app.withdraw_dispute(uuid, timestamptz),
    app.settle_dispute(uuid, text, text, timestamptz) to ${app_role};

-- As V023, plus the closing note: only an admin writes it, with the close.
create or replace function app.guard_campaign_update() returns trigger
    language plpgsql
as $$
begin
    if new.brand_profile_id is distinct from old.brand_profile_id then
        raise exception 'a campaign''s brand cannot change' using errcode = '42501';
    end if;
    if new.state is distinct from old.state
        and (old.state, new.state) not in (('DRAFT', 'OPEN'), ('OPEN', 'CLOSED'), ('CLOSED', 'COMPLETED')) then
        raise exception 'a campaign cannot move from % to %', old.state, new.state using errcode = '23514';
    end if;
    if new.state is distinct from old.state and new.state = 'COMPLETED' and not app.is_system() then
        raise exception 'only the system completes a campaign' using errcode = '42501';
    end if;
    if new.closing_note is distinct from old.closing_note
        and not (app.is_admin() and old.state = 'OPEN' and new.state = 'CLOSED') then
        raise exception 'only an admin writes a closing note, when closing the campaign' using errcode = '42501';
    end if;
    if not app.is_system() and not app.owns_brand_profile(old.brand_profile_id) then
        if (new.state is distinct from old.state and new.state <> 'CLOSED')
            or to_jsonb(new) - 'state' - 'closed_at' - 'closing_note' - 'updated_at'
                is distinct from to_jsonb(old) - 'state' - 'closed_at' - 'closing_note' - 'updated_at' then
            raise exception 'only its brand may change a campaign; an admin may only close it' using errcode = '42501';
        end if;
    end if;
    return new;
end
$$;

-- FR-09: the brand is told when an admin closes its campaign, with the admin's note.
create function app.notices_of_campaign() returns trigger
    language plpgsql security definer
    set search_path = public, pg_temp
as $$
begin
    if new.closing_note is not null then
        perform app.notify((select b.user_id from brand_profiles b where b.id = new.brand_profile_id),
            'campaign_closed_by_admin', jsonb_build_object('campaignTitle', new.title, 'detail', new.closing_note), new.id);
    end if;
    return null;
end
$$;

create trigger campaigns_notices
    after update on campaigns
    for each row when (old.state = 'OPEN' and new.state = 'CLOSED')
    execute function app.notices_of_campaign();
