-- V027: a line in the thread for each thing that happens to a deal (THE-21 M-03, PRD D6, FR-23, NFR-03).
--
-- The database writes the line with the change it records, in the same transaction, from what the
-- row says: a party can cause a line only by making the move itself. The functions that write run
-- as the table owner; nobody else may call the one that takes an event.
--
-- Events and their facts (the side that did it is the row's author_party):
--   deal_created            source (application | invitation), amount, pitch (from an application)
--   terms_edited, terms_accepted, terms_locked                          version
--   deliverable_submitted, deliverable_approved, changes_requested      title
--   payment_marked_paid, payment_unmarked, payment_not_received,
--   payment_confirmed, payment_auto_confirmed                           amount, sequence
--   deal_cancelled, deal_completed

create function app.write_system_line(target uuid, event text, party text, params jsonb) returns void
    language sql
as $$
    insert into messages (deal_id, kind, author_user_id, author_party, system_event, system_params)
    values (target, 'SYSTEM', case when party is null or app.is_system() then null else app.current_user_id() end,
            party, event, params)
$$;

revoke all on function app.write_system_line(uuid, text, text, jsonb) from public;

-- The thread's first line, dated when the deal was created: the creator's pitch and price, or that
-- the creator accepted the invitation and at what price. Does nothing when the line is there, or
-- when the deal has no first terms yet. Run by the terms trigger and, for deals older than this
-- migration, by the API at start-up as system code; a party who calls it is refused by the policy.
create function app.write_opening_line(target uuid) returns void
    language sql
as $$
    insert into messages (deal_id, kind, author_party, system_event, system_params, created_at)
    select d.id, 'SYSTEM', 'CREATOR', 'deal_created',
           jsonb_strip_nulls(jsonb_build_object(
               'source', lower(a.origin),
               'amount', t.price,
               'pitch', case when a.origin = 'APPLICATION' then nullif(btrim(a.pitch), '') end)),
           d.created_at
    from deals d
    join applications a on a.id = d.application_id
    join contract_terms t on t.deal_id = d.id and t.version = 1
    where d.id = target
    on conflict (deal_id) where system_event = 'deal_created' do nothing
$$;

create function app.system_lines_of_terms() returns trigger
    language plpgsql security definer
    set search_path = public, pg_temp
as $$
begin
    if tg_op = 'INSERT' then
        if new.version = 1 then
            perform app.write_opening_line(new.deal_id);
        else
            perform app.write_system_line(new.deal_id, 'terms_edited',
                case when new.edited_by in ('BRAND', 'CREATOR') then new.edited_by end,
                jsonb_build_object('version', new.version));
        end if;
        return null;
    end if;
    if old.accepted_by_brand_at is null and new.accepted_by_brand_at is not null then
        perform app.write_system_line(new.deal_id, 'terms_accepted', 'BRAND', jsonb_build_object('version', new.version));
    end if;
    if old.accepted_by_creator_at is null and new.accepted_by_creator_at is not null then
        perform app.write_system_line(new.deal_id, 'terms_accepted', 'CREATOR', jsonb_build_object('version', new.version));
    end if;
    return null;
end
$$;

create trigger contract_terms_system_lines
    after insert or update on contract_terms
    for each row execute function app.system_lines_of_terms();

create function app.system_lines_of_deal() returns trigger
    language plpgsql security definer
    set search_path = public, pg_temp
as $$
begin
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

create trigger deals_system_lines
    after update on deals
    for each row when (old.state is distinct from new.state)
    execute function app.system_lines_of_deal();

create function app.system_lines_of_deliverable() returns trigger
    language plpgsql security definer
    set search_path = public, pg_temp
as $$
begin
    if new.state = 'SUBMITTED' and new.submitted_at is distinct from old.submitted_at then
        perform app.write_system_line(new.deal_id, 'deliverable_submitted', 'CREATOR', jsonb_build_object('title', new.title));
    elsif old.state = 'SUBMITTED' and new.state = 'APPROVED' then
        perform app.write_system_line(new.deal_id, 'deliverable_approved', 'BRAND', jsonb_build_object('title', new.title));
    elsif old.state = 'SUBMITTED' and new.state = 'CHANGES_REQUESTED' then
        perform app.write_system_line(new.deal_id, 'changes_requested', 'BRAND', jsonb_build_object('title', new.title));
    end if;
    return null;
end
$$;

create trigger deliverables_system_lines
    after update on deliverables
    for each row execute function app.system_lines_of_deliverable();

-- A payment that goes back to pending with a note was reported by the creator; without one the
-- brand took it back. A payment confirmed by system code was confirmed by the daily job.
create function app.system_lines_of_payment() returns trigger
    language plpgsql security definer
    set search_path = public, pg_temp
as $$
declare
    facts constant jsonb := jsonb_build_object('amount', new.amount, 'sequence', new.sequence);
begin
    if old.state = 'PENDING' and new.state = 'MARKED_PAID' then
        perform app.write_system_line(new.deal_id, 'payment_marked_paid', 'BRAND', facts);
    elsif old.state = 'MARKED_PAID' and new.state = 'PENDING' then
        if new.not_received_note is not null then
            perform app.write_system_line(new.deal_id, 'payment_not_received', 'CREATOR', facts);
        else
            perform app.write_system_line(new.deal_id, 'payment_unmarked', 'BRAND', facts);
        end if;
    elsif old.state = 'MARKED_PAID' and new.state = 'CONFIRMED' then
        if app.is_system() then
            perform app.write_system_line(new.deal_id, 'payment_auto_confirmed', null, facts);
        else
            perform app.write_system_line(new.deal_id, 'payment_confirmed', 'CREATOR', facts);
        end if;
    end if;
    return null;
end
$$;

create trigger payments_system_lines
    after update on payments
    for each row execute function app.system_lines_of_payment();

grant execute on function app.write_opening_line(uuid) to ${app_role};
