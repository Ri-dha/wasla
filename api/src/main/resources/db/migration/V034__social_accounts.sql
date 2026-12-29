-- V034: a creator's connected platform accounts (THE-24 ST-01, FR-28, FR-29, NFR-03).
--
-- One account per platform for a creator, and a platform account belongs to one creator. The row
-- holds no token: those live in social_account_tokens (V035), which only system code reads.
-- Whoever reads the creator's profile reads the account; its owner may remove it; only system
-- code adds or changes one. followers, avg_views and engagement_rate repeat the latest snapshot
-- (V036) so lists and search read one row.

create table social_accounts (
    id                  uuid primary key default gen_random_uuid(),
    creator_profile_id  uuid        not null references creator_profiles (id) on delete cascade,
    platform            text        not null check (platform in ('INSTAGRAM', 'TIKTOK', 'YOUTUBE')),
    platform_account_id text        not null check (length(platform_account_id) between 1 and 200),
    handle              text        not null check (length(handle) between 1 and 120),
    status              text        not null default 'CONNECTED' check (status in ('CONNECTED', 'DISCONNECTED')),
    connected_at        timestamptz not null,
    last_synced_at      timestamptz,
    last_failure        text        check (last_failure in ('TEMPORARY', 'TOKEN_REFUSED')),
    last_failure_at     timestamptz,
    followers           bigint      check (followers >= 0),
    avg_views           bigint      check (avg_views >= 0),
    engagement_rate     numeric(7, 1) check (engagement_rate >= 0),
    created_at          timestamptz not null default now(),
    updated_at          timestamptz not null default now(),
    constraint social_accounts_creator_platform_key unique (creator_profile_id, platform),
    constraint social_accounts_platform_account_key unique (platform, platform_account_id)
);

create index social_accounts_status_idx on social_accounts (status, platform);

alter table social_accounts enable row level security;

-- The subquery runs under the profile's own policies, so an account is readable exactly when its
-- creator's profile is.
create policy social_accounts_select on social_accounts for select
    using (exists (select 1 from creator_profiles p where p.id = creator_profile_id));
create policy social_accounts_insert on social_accounts for insert
    with check (app.is_system());
create policy social_accounts_update on social_accounts for update
    using (app.is_system())
    with check (app.is_system());
create policy social_accounts_delete on social_accounts for delete
    using (app.is_system() or exists (select 1 from creator_profiles p
                                      where p.id = creator_profile_id and p.user_id = app.current_user_id()));
