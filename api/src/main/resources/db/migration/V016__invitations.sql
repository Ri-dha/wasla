-- V016: invitations (THE-17 AP-12, PRD C6, FR-03, FR-14, NFR-03).
--
-- The brand that owns an open campaign adds an INVITED row for a creator it can see. Only the
-- invited creator answers: ACCEPTED with a price while the campaign is open, or DECLINED. After a
-- decline the creator may still apply while the campaign is open, which reuses the row as a
-- withdrawn application does. The brand never moves a row to INVITED, so it cannot invite twice.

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
    elsif old.state in ('WITHDRAWN', 'DECLINED') and new.state = 'APPLIED' then
        if new.seen_by_brand or new.decided_at is not null
            or not exists (select 1 from campaigns c where c.id = new.campaign_id and c.state = 'OPEN') then
            raise exception 'a withdrawn or declined application is sent again as new, to an open campaign' using errcode = '23514';
        end if;
    elsif old.state = 'INVITED' and new.state = 'ACCEPTED' then
        if to_jsonb(new) - 'state' - 'decided_at' - 'proposed_price' - 'updated_at'
            is distinct from to_jsonb(old) - 'state' - 'decided_at' - 'proposed_price' - 'updated_at' then
            raise exception 'accepting an invitation changes only the state and the price' using errcode = '42501';
        end if;
        if new.proposed_price is null or new.decided_at is null
            or not exists (select 1 from campaigns c where c.id = new.campaign_id and c.state = 'OPEN') then
            raise exception 'an invitation is accepted with a price, while the campaign is open' using errcode = '23514';
        end if;
    elsif old.state = 'INVITED' and new.state = 'DECLINED' then
        if to_jsonb(new) - 'state' - 'decided_at' - 'updated_at'
            is distinct from to_jsonb(old) - 'state' - 'decided_at' - 'updated_at' then
            raise exception 'declining changes nothing but the state' using errcode = '42501';
        end if;
    else
        raise exception 'a creator cannot move an application from % to %', old.state, new.state using errcode = '23514';
    end if;
    return new;
end
$$;

-- The subquery on creator_profiles runs under its policies: only a visible creator can be invited.
drop policy applications_insert on applications;
create policy applications_insert on applications for insert
    with check (app.is_system()
        or (app.owns_creator_profile(creator_profile_id) and state = 'APPLIED' and origin = 'APPLICATION'
            and exists (select 1 from campaigns c where c.id = campaign_id and c.state = 'OPEN'))
        or (app.owns_campaign(campaign_id) and state = 'INVITED' and origin = 'INVITATION'
            and pitch = '' and proposed_price is null and decided_at is null
            and exists (select 1 from campaigns c where c.id = campaign_id and c.state = 'OPEN')
            and exists (select 1 from creator_profiles p where p.id = creator_profile_id)));
