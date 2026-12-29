-- V036: one snapshot of an account's numbers per day (THE-24 ST-01, FR-06, FR-29, IF-03, NFR-03).
--
-- Only the normalised numbers are stored, never a platform's raw answer. day is the day in
-- Asia/Baghdad; a second read on the same day replaces the first. Whoever reads the account reads
-- its snapshots; only system code writes one; removing the account removes them.

create table stats_snapshots (
    id                  uuid primary key default gen_random_uuid(),
    account_id          uuid        not null references social_accounts (id) on delete cascade,
    day                 date        not null,
    followers           bigint      not null check (followers >= 0),
    -- Averages over the posts counted: the account's last 12, or fewer when it has fewer.
    posts_counted       integer     not null check (posts_counted between 0 and 12),
    avg_views           bigint      not null check (avg_views >= 0),
    avg_likes           bigint      not null check (avg_likes >= 0),
    avg_comments        bigint      not null check (avg_comments >= 0),
    -- Percent: (likes + comments) per post, over followers.
    engagement_rate     numeric(7, 1) not null check (engagement_rate >= 0),
    -- [{"label": "IQ", "percent": 82}], null when the platform does not share it.
    audience_by_country jsonb       check (audience_by_country is null or jsonb_typeof(audience_by_country) = 'array'),
    audience_by_age     jsonb       check (audience_by_age is null or jsonb_typeof(audience_by_age) = 'array'),
    taken_at            timestamptz not null,
    created_at          timestamptz not null default now(),
    updated_at          timestamptz not null default now(),
    constraint stats_snapshots_account_day_key unique (account_id, day)
);

alter table stats_snapshots enable row level security;

create policy stats_snapshots_select on stats_snapshots for select
    using (exists (select 1 from social_accounts a where a.id = account_id));
create policy stats_snapshots_insert on stats_snapshots for insert
    with check (app.is_system());
create policy stats_snapshots_update on stats_snapshots for update
    using (app.is_system())
    with check (app.is_system());
create policy stats_snapshots_delete on stats_snapshots for delete
    using (app.is_system());
