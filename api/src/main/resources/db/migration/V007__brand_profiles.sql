-- V007: brand profiles (PRD A4, FR-03, NFR-03). One row per brand account, created at sign-up.
--
-- SRS access table: a brand reads all and writes its own, a creator reads all, an admin all.
-- Rows are added only by system code (sign-up) and go away with their user.

create table brand_profiles (
    id           uuid primary key default gen_random_uuid(),
    user_id      uuid        not null unique references users (id) on delete cascade,
    name         text        not null check (length(name) between 1 and 120),
    contact_name text        check (contact_name is null or length(contact_name) between 1 and 120),
    logo_file_id uuid        references files (id),
    website      text        check (website is null or length(website) between 1 and 300),
    industry_id  text        references industries (id),
    country      text        not null default 'IQ' check (length(country) = 2),
    city_id      text        references cities (id),
    description  text        check (description is null or length(description) between 1 and 600),
    created_at   timestamptz not null default now(),
    updated_at   timestamptz not null default now()
);

alter table brand_profiles enable row level security;

create policy brand_profiles_select on brand_profiles for select
    using (app.current_user_id() is not null or app.is_system());
create policy brand_profiles_insert on brand_profiles for insert
    with check (app.is_system());
create policy brand_profiles_update on brand_profiles for update
    using (user_id = app.current_user_id() or app.is_admin() or app.is_system())
    with check (user_id = app.current_user_id() or app.is_admin() or app.is_system());

grant select, insert, update on brand_profiles to ${app_role};
revoke delete on brand_profiles from ${app_role};

-- Brands that signed up before this table existed.
insert into brand_profiles (user_id, name)
select id, display_name from users where role = 'BRAND'
on conflict (user_id) do nothing;
