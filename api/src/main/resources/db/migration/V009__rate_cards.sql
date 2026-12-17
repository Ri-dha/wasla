-- V009: a creator's rate card: one starting price per platform and format, in whole IQD (THE-13 P-07, FR-05, NFR-03).
--
-- A rate is readable exactly when its profile is (V008): the subquery on creator_profiles runs
-- under that table's policies. The profile's owner adds, changes and removes rates; so may an admin.

create table rate_cards (
    id                 uuid primary key default gen_random_uuid(),
    creator_profile_id uuid        not null references creator_profiles (id) on delete cascade,
    platform           text        not null check (platform in ('INSTAGRAM', 'TIKTOK', 'YOUTUBE')),
    format             text        not null check (format in ('POST', 'REEL', 'STORY', 'VIDEO')),
    price              bigint      not null check (price > 0),
    quantity           integer     not null default 1 check (quantity between 1 and 20),
    created_at         timestamptz not null default now(),
    updated_at         timestamptz not null default now(),
    constraint rate_cards_platform_format_key unique (creator_profile_id, platform, format)
);

create function app.owns_creator_profile(profile_id uuid) returns boolean
    language sql stable
as $$
    select exists (select 1 from creator_profiles where id = profile_id and user_id = app.current_user_id())
$$;

alter table rate_cards enable row level security;

create policy rate_cards_select on rate_cards for select
    using (exists (select 1 from creator_profiles p where p.id = creator_profile_id));
create policy rate_cards_insert on rate_cards for insert
    with check (app.owns_creator_profile(creator_profile_id) or app.is_admin() or app.is_system());
create policy rate_cards_update on rate_cards for update
    using (app.owns_creator_profile(creator_profile_id) or app.is_admin() or app.is_system())
    with check (app.owns_creator_profile(creator_profile_id) or app.is_admin() or app.is_system());
create policy rate_cards_delete on rate_cards for delete
    using (app.owns_creator_profile(creator_profile_id) or app.is_admin() or app.is_system());

grant select, insert, update, delete on rate_cards to ${app_role};
grant execute on function app.owns_creator_profile(uuid) to ${app_role};
