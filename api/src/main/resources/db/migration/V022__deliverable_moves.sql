-- V022: submitting and reviewing deliverables (THE-19, PRD D3, D4, FR-03, FR-20, FR-21, NFR-03).
--
-- The deal's creator submits a deliverable (again while it waits, or after changes were asked);
-- the deal's brand approves it or asks for changes, which uses one of the agreed revisions. The
-- deal is in review while any deliverable waits for the brand and active otherwise. An approved
-- deliverable never changes again. A screenshot is read by the deal's two parties and admins.

alter table deals
    add column revisions_used integer not null default 0 check (revisions_used >= 0);

alter table deliverables
    add constraint deliverables_post_url_length check (post_url is null or length(post_url) between 1 and 2000),
    add constraint deliverables_change_note_length check (change_note is null or length(change_note) between 1 and 1000),
    add constraint deliverables_submission_complete check (state = 'TODO' or (post_url is not null and submitted_at is not null)),
    add constraint deliverables_approved_at_set check (state <> 'APPROVED' or approved_at is not null);

create index deliverables_screenshot_idx on deliverables (screenshot_file_id) where screenshot_file_id is not null;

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

-- Policies cannot restrict columns or state moves, so this does.
create function app.guard_deliverable_update() returns trigger
    language plpgsql
as $$
declare
    deal deals%rowtype;
    changed jsonb;
begin
    if new.deal_id is distinct from old.deal_id or new.position is distinct from old.position
        or new.title is distinct from old.title or new.type is distinct from old.type
        or new.platform is distinct from old.platform or new.due_date is distinct from old.due_date then
        raise exception 'what a deliverable asks for cannot change' using errcode = '42501';
    end if;
    if app.is_system() then
        return new;
    end if;
    if old.state = 'APPROVED' then
        raise exception 'an approved deliverable never changes' using errcode = '23514';
    end if;
    select * into deal from deals d where d.id = old.deal_id;
    if not found or deal.state not in ('ACTIVE', 'IN_REVIEW') then
        raise exception 'a deliverable moves only while its deal is active or in review' using errcode = '23514';
    end if;
    select coalesce(jsonb_object_agg(n.key, n.value), '{}'::jsonb) into changed
    from jsonb_each(to_jsonb(new)) n
    where n.key <> 'updated_at' and n.value is distinct from to_jsonb(old) -> n.key;

    if app.owns_creator_profile(deal.creator_profile_id) then
        if new.state <> 'SUBMITTED' then
            raise exception 'a creator cannot move a deliverable from % to %', old.state, new.state using errcode = '23514';
        end if;
        if changed - 'state' - 'post_url' - 'screenshot_file_id' - 'submitted_at' <> '{}'::jsonb
            or new.submitted_at is not distinct from old.submitted_at then
            raise exception 'submitting sets the post link, the screenshot and the time, nothing else' using errcode = '42501';
        end if;
        if new.screenshot_file_id is not null and not exists (
            select 1 from files f where f.id = new.screenshot_file_id and f.owner_id = app.current_user_id()
                                    and f.purpose = 'DELIVERABLE_SCREENSHOT') then
            raise exception 'a screenshot is a file its creator uploaded as a deliverable screenshot' using errcode = '42501';
        end if;
    elsif app.owns_brand_profile(deal.brand_profile_id) then
        if old.state <> 'SUBMITTED' or new.state not in ('APPROVED', 'CHANGES_REQUESTED') then
            raise exception 'a brand cannot move a deliverable from % to %', old.state, new.state using errcode = '23514';
        end if;
        if new.state = 'APPROVED' and changed - 'state' - 'approved_at' <> '{}'::jsonb then
            raise exception 'approving sets the time, nothing else' using errcode = '42501';
        end if;
        if new.state = 'CHANGES_REQUESTED' and (changed - 'state' - 'change_note' <> '{}'::jsonb or new.change_note is null) then
            raise exception 'asking for changes sets the note, nothing else' using errcode = '42501';
        end if;
    else
        raise exception 'only the deal''s brand or creator may change a deliverable' using errcode = '42501';
    end if;
    return new;
end
$$;

create trigger deliverables_guard_update
    before update on deliverables
    for each row execute function app.guard_deliverable_update();

drop policy deliverables_update on deliverables;
create policy deliverables_update on deliverables for update
    using (app.is_system() or exists (select 1 from deals d where d.id = deal_id
                                      and app.is_deal_party(d.brand_profile_id, d.creator_profile_id)))
    with check (app.is_system() or exists (select 1 from deals d where d.id = deal_id
                                           and app.is_deal_party(d.brand_profile_id, d.creator_profile_id)));

-- The subquery on deliverables runs under its policies: whoever reads the deal reads the
-- screenshot its deliverable holds now, and no earlier one.
drop policy files_select on files;
create policy files_select on files for select
    using (owner_id = app.current_user_id() or app.is_admin() or app.is_system()
        or (purpose = 'DELIVERABLE_SCREENSHOT'
            and exists (select 1 from deliverables d where d.screenshot_file_id = files.id)));
