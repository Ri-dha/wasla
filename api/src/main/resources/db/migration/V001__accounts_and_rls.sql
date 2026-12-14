-- V001: accounts, auth tokens, audit log, and the row-level security framework.
--
-- Tenancy model (SRS "Data requirements", NFR-03):
--   * Flyway runs as the database owner; the API connects as ${app_role}, which is
--     not the owner and has no BYPASSRLS, so every policy below applies to it.
--   * The API sets three transaction-local settings at the start of every transaction
--     (see RlsJpaTransactionManager):
--       wasla.user_id  the signed-in user's id, or ''
--       wasla.role     BRAND, CREATOR, ADMIN, or ''
--       wasla.system   'on' only inside RlsContext.asSystem(...) (sign-up, login,
--                      token refresh, email verification, scheduled jobs)

create schema if not exists app;

create function app.current_user_id() returns uuid
    language sql stable
as $$ select nullif(current_setting('wasla.user_id', true), '')::uuid $$;

create function app.current_user_role() returns text
    language sql stable
as $$ select nullif(current_setting('wasla.role', true), '') $$;

create function app.is_admin() returns boolean
    language sql stable
as $$ select coalesce(app.current_user_role() = 'ADMIN', false) $$;

create function app.is_system() returns boolean
    language sql stable
as $$ select coalesce(current_setting('wasla.system', true) = 'on', false) $$;

-- Users ----------------------------------------------------------------------

create table users (
    id                uuid primary key default gen_random_uuid(),
    email             text        not null,
    password_hash     text,
    role              text        not null check (role in ('BRAND', 'CREATOR', 'ADMIN')),
    status            text        not null default 'ACTIVE' check (status in ('ACTIVE', 'SUSPENDED')),
    display_name      text        not null check (length(display_name) between 1 and 120),
    locale            text        not null default 'ar' check (locale in ('ar', 'en', 'ckb')),
    email_verified_at timestamptz,
    created_at        timestamptz not null default now(),
    updated_at        timestamptz not null default now()
);

create unique index users_email_lower_key on users (lower(email));

alter table users enable row level security;

create policy users_select on users for select
    using (id = app.current_user_id() or app.is_admin() or app.is_system());
create policy users_insert on users for insert
    with check (app.is_system());
create policy users_update on users for update
    using (id = app.current_user_id() or app.is_admin() or app.is_system())
    with check (id = app.current_user_id() or app.is_admin() or app.is_system());
create policy users_delete on users for delete
    using (app.is_admin() or app.is_system());

-- Refresh tokens (rotated on every use; only the SHA-256 hash is stored) ------

create table refresh_tokens (
    id          uuid primary key default gen_random_uuid(),
    user_id     uuid        not null references users (id) on delete cascade,
    token_hash  text        not null unique,
    expires_at  timestamptz not null,
    revoked_at  timestamptz,
    created_at  timestamptz not null default now(),
    updated_at  timestamptz not null default now()
);

create index refresh_tokens_user_idx on refresh_tokens (user_id);

alter table refresh_tokens enable row level security;
create policy refresh_tokens_system on refresh_tokens
    using (app.is_system()) with check (app.is_system());

-- Email verification tokens --------------------------------------------------

create table email_verification_tokens (
    id          uuid primary key default gen_random_uuid(),
    user_id     uuid        not null references users (id) on delete cascade,
    token_hash  text        not null unique,
    expires_at  timestamptz not null,
    used_at     timestamptz,
    created_at  timestamptz not null default now(),
    updated_at  timestamptz not null default now()
);

create index email_verification_tokens_user_idx on email_verification_tokens (user_id);

alter table email_verification_tokens enable row level security;
create policy email_verification_tokens_system on email_verification_tokens
    using (app.is_system()) with check (app.is_system());

-- Audit log (who changed what, from which state to which, when) ---------------

create table audit_log (
    id          uuid primary key default gen_random_uuid(),
    actor_id    uuid references users (id) on delete set null,
    entity_type text        not null,
    entity_id   uuid        not null,
    action      text        not null,
    from_state  text,
    to_state    text,
    created_at  timestamptz not null default now(),
    updated_at  timestamptz not null default now()
);

create index audit_log_entity_idx on audit_log (entity_type, entity_id);

alter table audit_log enable row level security;
create policy audit_log_insert on audit_log for insert
    with check (app.is_system() or actor_id = app.current_user_id());
create policy audit_log_select on audit_log for select
    using (app.is_admin() or app.is_system());

-- Grants for the API role ------------------------------------------------------

grant usage on schema app to ${app_role};
grant execute on all functions in schema app to ${app_role};
grant usage on schema public to ${app_role};
grant select, insert, update, delete on users, refresh_tokens, email_verification_tokens to ${app_role};
grant select, insert on audit_log to ${app_role};

-- Tables added by later migrations get the same table privileges by default;
-- each migration still enables RLS and writes its own policies.
alter default privileges in schema public
    grant select, insert, update, delete on tables to ${app_role};
