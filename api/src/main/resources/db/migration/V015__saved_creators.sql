-- V015: the creators a brand saved (THE-17 S-03, PRD S3, FR-03, NFR-03).
--
-- A brand reads, adds and removes only its own rows and saves only a creator it can see. An admin
-- reads all. A creator reads none: nobody learns who saved them. Rows are never updated.

create table saved_creators (
    brand_profile_id   uuid        not null references brand_profiles (id) on delete cascade,
    creator_profile_id uuid        not null references creator_profiles (id) on delete cascade,
    created_at         timestamptz not null default now(),
    primary key (brand_profile_id, creator_profile_id)
);

create index saved_creators_creator_idx on saved_creators (creator_profile_id);

alter table saved_creators enable row level security;

create policy saved_creators_select on saved_creators for select
    using (app.owns_brand_profile(brand_profile_id) or app.is_admin() or app.is_system());
-- The subquery on creator_profiles runs under its policies: only a visible creator can be saved.
create policy saved_creators_insert on saved_creators for insert
    with check (app.is_system() or (app.owns_brand_profile(brand_profile_id)
        and exists (select 1 from creator_profiles p where p.id = creator_profile_id)));
create policy saved_creators_delete on saved_creators for delete
    using (app.owns_brand_profile(brand_profile_id) or app.is_system());

grant select, insert, delete on saved_creators to ${app_role};
revoke update on saved_creators from ${app_role};
