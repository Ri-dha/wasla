-- V023: marking payments paid and confirming them (THE-20, PRD P1 to P4, D5, FR-09, FR-22, FR-25, FR-26, NFR-03).
--
-- The deal's brand marks a pending payment paid and may take that back; the deal's creator
-- confirms a marked payment or reports it as not received, with a note. A confirmed payment never
-- changes, for system code too. Only system code completes a deal, once every deliverable is
-- approved and every payment confirmed (the API checks that), and a campaign. A receipt is read by the deal's two
-- parties and admins.

alter table payments
    add column not_received_note text,
    add constraint payments_reference_length check (reference is null or length(reference) between 1 and 120),
    add constraint payments_note_length check (not_received_note is null or length(not_received_note) between 1 and 500),
    add constraint payments_pending_is_bare check (state <> 'PENDING'
        or (reference is null and receipt_file_id is null and marked_paid_at is null and confirmed_at is null)),
    add constraint payments_marked_at_set check (state = 'PENDING' or marked_paid_at is not null),
    add constraint payments_confirmed_at_set check ((state = 'CONFIRMED') = (confirmed_at is not null)),
    add constraint payments_note_only_pending check (state = 'PENDING' or not_received_note is null);

create index payments_receipt_idx on payments (receipt_file_id) where receipt_file_id is not null;
create index payments_marked_idx on payments (marked_paid_at) where state = 'MARKED_PAID';

-- Policies cannot restrict columns or state moves, so this does.
create function app.guard_payment_update() returns trigger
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

create trigger payments_guard_update
    before update on payments
    for each row execute function app.guard_payment_update();

drop policy payments_update on payments;
create policy payments_update on payments for update
    using (app.is_system() or exists (select 1 from deals d where d.id = deal_id
                                      and app.is_deal_party(d.brand_profile_id, d.creator_profile_id)))
    with check (app.is_system() or exists (select 1 from deals d where d.id = deal_id
                                           and app.is_deal_party(d.brand_profile_id, d.creator_profile_id)));

-- The subqueries run under the policies of deliverables and payments: whoever reads the deal reads
-- the screenshot or receipt one of its rows holds now, and no earlier one.
drop policy files_select on files;
create policy files_select on files for select
    using (owner_id = app.current_user_id() or app.is_admin() or app.is_system()
        or (purpose = 'DELIVERABLE_SCREENSHOT'
            and exists (select 1 from deliverables d where d.screenshot_file_id = files.id))
        or (purpose = 'PAYMENT_RECEIPT'
            and exists (select 1 from payments p where p.receipt_file_id = files.id)));

-- As V022, plus: only system code completes a deal, and only from active.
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

-- As V010, plus: only system code completes a campaign.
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
    if not app.is_system() and not app.owns_brand_profile(old.brand_profile_id) then
        if (new.state is distinct from old.state and new.state <> 'CLOSED')
            or to_jsonb(new) - 'state' - 'closed_at' - 'updated_at'
                is distinct from to_jsonb(old) - 'state' - 'closed_at' - 'updated_at' then
            raise exception 'only its brand may change a campaign; an admin may only close it' using errcode = '42501';
        end if;
    end if;
    return new;
end
$$;
