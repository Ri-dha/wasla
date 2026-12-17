-- V010: campaigns with their platforms, deliverable types and niches (THE-14 C-01, PRD C1, C2, FR-03, FR-08, FR-09, NFR-03).
--
-- SRS access table: the owning brand reads and writes its own campaigns in any state. Any other
-- signed-in user reads a campaign only while it is OPEN and its brand's account is active and
-- approved. An admin reads all and may only close one. A request with no user reads nothing.

create table campaigns (
    id                   uuid primary key default gen_random_uuid(),
    brand_profile_id     uuid        not null references brand_profiles (id) on delete cascade,
    title                text        not null check (length(title) between 1 and 120),
    summary              text        check (summary is null or length(summary) between 1 and 160),
    brief                text        check (brief is null or length(brief) between 1 and 4000),
    requirements         text[]      not null default '{}' check (cardinality(requirements) <= 10),
    -- Whole IQD per creator.
    budget_min           bigint      check (budget_min is null or budget_min > 0),
    budget_max           bigint      check (budget_max is null or budget_max > 0),
    target_country       text        not null default 'IQ' check (length(target_country) = 2),
    follower_min         bigint      not null default 0 check (follower_min >= 0),
    application_deadline date,
    content_due_date     date,
    state                text        not null default 'DRAFT' check (state in ('DRAFT', 'OPEN', 'CLOSED', 'COMPLETED')),
    published_at         timestamptz,
    closed_at            timestamptz,
    created_at           timestamptz not null default now(),
    updated_at           timestamptz not null default now(),
    constraint campaigns_budget_order check (budget_min is null or budget_max is null or budget_min <= budget_max),
    constraint campaigns_dates_order check (application_deadline is null or content_due_date is null
        or content_due_date >= application_deadline),
    -- Only a draft may have gaps.
    constraint campaigns_published_complete check (state = 'DRAFT' or (brief is not null and budget_min is not null
        and budget_max is not null and application_deadline is not null and content_due_date is not null
        and published_at is not null)),
    constraint campaigns_closed_at check ((state in ('CLOSED', 'COMPLETED')) = (closed_at is not null))
);

create index campaigns_brand_idx on campaigns (brand_profile_id, created_at desc);
-- The daily job looks for open campaigns past their deadline.
create index campaigns_open_deadline_idx on campaigns (application_deadline) where state = 'OPEN';

create table campaign_platforms (
    campaign_id uuid        not null references campaigns (id) on delete cascade,
    platform    text        not null check (platform in ('INSTAGRAM', 'TIKTOK', 'YOUTUBE')),
    created_at  timestamptz not null default now(),
    primary key (campaign_id, platform)
);

create table campaign_deliverable_types (
    campaign_id      uuid        not null references campaigns (id) on delete cascade,
    deliverable_type text        not null check (deliverable_type in ('POST', 'REEL', 'STORY', 'VIDEO')),
    created_at       timestamptz not null default now(),
    primary key (campaign_id, deliverable_type)
);

-- At most 3 niches: positions 0 to 2, one row each.
create table campaign_niches (
    campaign_id uuid        not null references campaigns (id) on delete cascade,
    position    integer     not null check (position between 0 and 2),
    niche_id    text        not null references niches (id),
    created_at  timestamptz not null default now(),
    primary key (campaign_id, position),
    constraint campaign_niches_distinct unique (campaign_id, niche_id) deferrable initially deferred
);

create function app.owns_brand_profile(profile_id uuid) returns boolean
    language sql stable
as $$
    select exists (select 1 from brand_profiles where id = profile_id and user_id = app.current_user_id())
$$;

create function app.is_visible_brand(profile_id uuid) returns boolean
    language sql stable
as $$
    select exists (select 1 from brand_profiles b where b.id = profile_id and app.is_visible_account(b.user_id))
$$;

-- The lists of a campaign change only while it is a draft: they are locked once it is open.
create function app.owns_draft_campaign(target uuid) returns boolean
    language sql stable
as $$
    select exists (select 1 from campaigns c
                   where c.id = target and c.state = 'DRAFT' and app.owns_brand_profile(c.brand_profile_id))
$$;

-- Policies cannot restrict columns, so this does: FR-09 state moves only forward, a campaign never
-- changes brand, and an admin (who may update any row) changes nothing but the move to CLOSED.
create function app.guard_campaign_update() returns trigger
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

create trigger campaigns_guard_update
    before update on campaigns
    for each row execute function app.guard_campaign_update();

-- Checked at commit, when the lists are in place: a published campaign has at least one platform,
-- deliverable type and niche.
create function app.check_campaign_lists() returns trigger
    language plpgsql
as $$
begin
    if new.state <> 'DRAFT' and not (
        exists (select 1 from campaign_platforms where campaign_id = new.id)
        and exists (select 1 from campaign_deliverable_types where campaign_id = new.id)
        and exists (select 1 from campaign_niches where campaign_id = new.id)) then
        raise exception 'a published campaign needs a platform, a deliverable type and a niche' using errcode = '23514';
    end if;
    return null;
end
$$;

create constraint trigger campaigns_published_lists
    after insert or update of state on campaigns
    deferrable initially deferred
    for each row execute function app.check_campaign_lists();

alter table campaigns enable row level security;
alter table campaign_platforms enable row level security;
alter table campaign_deliverable_types enable row level security;
alter table campaign_niches enable row level security;

create policy campaigns_select on campaigns for select
    using (app.owns_brand_profile(brand_profile_id) or app.is_admin() or app.is_system()
        or (app.current_user_id() is not null and state = 'OPEN' and app.is_visible_brand(brand_profile_id)));
create policy campaigns_insert on campaigns for insert
    with check (app.is_system() or (state = 'DRAFT' and app.owns_brand_profile(brand_profile_id)));
create policy campaigns_update on campaigns for update
    using (app.owns_brand_profile(brand_profile_id) or app.is_admin() or app.is_system())
    with check (app.owns_brand_profile(brand_profile_id) or app.is_admin() or app.is_system());
create policy campaigns_delete on campaigns for delete
    using (state = 'DRAFT' and app.owns_brand_profile(brand_profile_id));

-- The lists follow their campaign: the subquery on campaigns runs under its policies, so a row is
-- readable exactly when its campaign is.
create policy campaign_platforms_select on campaign_platforms for select
    using (exists (select 1 from campaigns c where c.id = campaign_id));
create policy campaign_platforms_insert on campaign_platforms for insert
    with check (app.is_system() or app.owns_draft_campaign(campaign_id));
create policy campaign_platforms_delete on campaign_platforms for delete
    using (app.is_system() or app.owns_draft_campaign(campaign_id));

create policy campaign_deliverable_types_select on campaign_deliverable_types for select
    using (exists (select 1 from campaigns c where c.id = campaign_id));
create policy campaign_deliverable_types_insert on campaign_deliverable_types for insert
    with check (app.is_system() or app.owns_draft_campaign(campaign_id));
create policy campaign_deliverable_types_delete on campaign_deliverable_types for delete
    using (app.is_system() or app.owns_draft_campaign(campaign_id));

create policy campaign_niches_select on campaign_niches for select
    using (exists (select 1 from campaigns c where c.id = campaign_id));
create policy campaign_niches_insert on campaign_niches for insert
    with check (app.is_system() or app.owns_draft_campaign(campaign_id));
create policy campaign_niches_update on campaign_niches for update
    using (app.is_system() or app.owns_draft_campaign(campaign_id))
    with check (app.is_system() or app.owns_draft_campaign(campaign_id));
create policy campaign_niches_delete on campaign_niches for delete
    using (app.is_system() or app.owns_draft_campaign(campaign_id));

grant select, insert, update, delete on campaigns, campaign_niches to ${app_role};
grant select, insert, delete on campaign_platforms, campaign_deliverable_types to ${app_role};
revoke update on campaign_platforms, campaign_deliverable_types from ${app_role};
grant execute on function app.owns_brand_profile(uuid), app.is_visible_brand(uuid), app.owns_draft_campaign(uuid) to ${app_role};
