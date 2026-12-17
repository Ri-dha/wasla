-- V012: a creator's application to a campaign (THE-15 AP-01, PRD C3, C4, FR-03, FR-11, FR-12, NFR-03).
--
-- SRS access table: the creator reads and creates their own; the brand that owns the campaign
-- reads its applications (its updates arrive with THE-16); an admin reads all. One row per
-- campaign and creator: applying again after a withdrawal reuses the row.

create table applications (
    id                 uuid primary key default gen_random_uuid(),
    campaign_id        uuid        not null references campaigns (id) on delete cascade,
    creator_profile_id uuid        not null references creator_profiles (id) on delete cascade,
    state              text        not null default 'APPLIED' check (state in
        ('INVITED', 'APPLIED', 'SHORTLISTED', 'ACCEPTED', 'REJECTED', 'DECLINED', 'WITHDRAWN')),
    origin             text        not null default 'APPLICATION' check (origin in ('APPLICATION', 'INVITATION')),
    pitch              text        not null default '' check (length(pitch) <= 1000),
    -- Whole IQD.
    proposed_price     bigint      check (proposed_price is null or proposed_price > 0),
    -- When the current application was sent; moves when a withdrawn one is sent again.
    applied_at         timestamptz not null default now(),
    decided_at         timestamptz,
    seen_by_brand      boolean     not null default false,
    created_at         timestamptz not null default now(),
    updated_at         timestamptz not null default now(),
    constraint applications_campaign_creator_key unique (campaign_id, creator_profile_id)
);

create index applications_creator_idx on applications (creator_profile_id, applied_at desc);

create function app.owns_campaign(target uuid) returns boolean
    language sql stable
as $$
    select exists (select 1 from campaigns c where c.id = target and app.owns_brand_profile(c.brand_profile_id))
$$;

-- The campaigns policy asks this and the applications policy reads campaigns: as plain policy
-- subqueries the two would call each other without end. Running as the table owner, this reads
-- applications without their policies and gives back one boolean.
create function app.has_application_on(target uuid) returns boolean
    language sql stable security definer
    set search_path = public, pg_temp
as $$
    select exists (select 1 from applications a
                   join creator_profiles p on p.id = a.creator_profile_id
                   where a.campaign_id = target and p.user_id = app.current_user_id())
$$;

-- Policies cannot restrict columns or state moves, so this does. A creator may only withdraw
-- (from applied or shortlisted) and send a withdrawn application again while the campaign is open.
create function app.guard_application_update() returns trigger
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
    if not app.owns_creator_profile(old.creator_profile_id) then
        raise exception 'only its creator may change an application' using errcode = '42501';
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

create trigger applications_guard_update
    before update on applications
    for each row execute function app.guard_application_update();

alter table applications enable row level security;

create policy applications_select on applications for select
    using (app.owns_creator_profile(creator_profile_id) or app.owns_campaign(campaign_id)
        or app.is_admin() or app.is_system());
create policy applications_insert on applications for insert
    with check (app.is_system() or (app.owns_creator_profile(creator_profile_id)
        and state = 'APPLIED' and origin = 'APPLICATION'
        and exists (select 1 from campaigns c where c.id = campaign_id and c.state = 'OPEN')));
create policy applications_update on applications for update
    using (app.owns_creator_profile(creator_profile_id) or app.is_system())
    with check (app.owns_creator_profile(creator_profile_id) or app.is_system());

grant select, insert, update on applications to ${app_role};
grant execute on function app.owns_campaign(uuid), app.has_application_on(uuid) to ${app_role};

-- A creator keeps reading a campaign they have an application on, whatever its state, so their
-- applications page still works after it closes. The lists (platforms, deliverable types, niches)
-- follow through their own policies, which read campaigns.
drop policy campaigns_select on campaigns;
create policy campaigns_select on campaigns for select
    using (app.owns_brand_profile(brand_profile_id) or app.is_admin() or app.is_system()
        or (app.current_user_id() is not null and state = 'OPEN' and app.is_visible_brand(brand_profile_id))
        or app.has_application_on(id));
