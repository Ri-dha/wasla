-- V013: the brand's side of applications (THE-16 AP-09, PRD C5, FR-03, FR-13, NFR-03).
--
-- The brand that owns the campaign may shortlist and take off the shortlist, accept or reject an
-- application that is applied or shortlisted, and mark its applications as seen. Admins still only
-- read. A creator's rules are as in V012.

create or replace function app.guard_application_update() returns trigger
    language plpgsql
as $$
begin
    if new.campaign_id is distinct from old.campaign_id
        or new.creator_profile_id is distinct from old.creator_profile_id
        or new.origin is distinct from old.origin then
        raise exception 'an application''s campaign, creator and origin cannot change' using errcode = '42501';
    end if;
    if app.is_system() then
        return new;
    end if;
    if app.owns_campaign(old.campaign_id) then
        if to_jsonb(new) - 'state' - 'decided_at' - 'seen_by_brand' - 'updated_at'
            is distinct from to_jsonb(old) - 'state' - 'decided_at' - 'seen_by_brand' - 'updated_at' then
            raise exception 'a brand changes only an application''s state and whether it was seen' using errcode = '42501';
        end if;
        if old.seen_by_brand and not new.seen_by_brand then
            raise exception 'a seen application cannot become unseen' using errcode = '23514';
        end if;
        if new.state = old.state then
            if new.decided_at is distinct from old.decided_at then
                raise exception 'the decision time changes only with the state' using errcode = '23514';
            end if;
        elsif not ((old.state = 'APPLIED' and new.state = 'SHORTLISTED')
            or (old.state = 'SHORTLISTED' and new.state = 'APPLIED')
            or (old.state in ('APPLIED', 'SHORTLISTED') and new.state in ('ACCEPTED', 'REJECTED'))) then
            raise exception 'a brand cannot move an application from % to %', old.state, new.state using errcode = '23514';
        end if;
        return new;
    end if;
    if not app.owns_creator_profile(old.creator_profile_id) then
        raise exception 'only its creator or the campaign''s brand may change an application' using errcode = '42501';
    end if;
    if old.state in ('APPLIED', 'SHORTLISTED') and new.state = 'WITHDRAWN' then
        if to_jsonb(new) - 'state' - 'decided_at' - 'updated_at'
            is distinct from to_jsonb(old) - 'state' - 'decided_at' - 'updated_at' then
            raise exception 'withdrawing changes nothing but the state' using errcode = '42501';
        end if;
    elsif old.state = 'WITHDRAWN' and new.state = 'APPLIED' then
        if new.seen_by_brand or new.decided_at is not null
            or not exists (select 1 from campaigns c where c.id = new.campaign_id and c.state = 'OPEN') then
            raise exception 'a withdrawn application is sent again as new, to an open campaign' using errcode = '23514';
        end if;
    else
        raise exception 'a creator cannot move an application from % to %', old.state, new.state using errcode = '23514';
    end if;
    return new;
end
$$;

drop policy applications_update on applications;
create policy applications_update on applications for update
    using (app.owns_creator_profile(creator_profile_id) or app.owns_campaign(campaign_id) or app.is_system())
    with check (app.owns_creator_profile(creator_profile_id) or app.owns_campaign(campaign_id) or app.is_system());

create index applications_campaign_idx on applications (campaign_id, state);
