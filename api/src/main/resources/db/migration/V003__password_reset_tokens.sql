-- V003: password reset tokens (FR-02).
--
-- Same shape and tenancy as email_verification_tokens (V001): only the SHA-256 hash of the
-- token is stored, and only system code (RlsContext.asSystem) may read or write the rows,
-- because a reset runs before a user is signed in (NFR-03).

create table password_reset_tokens (
    id          uuid primary key default gen_random_uuid(),
    user_id     uuid        not null references users (id) on delete cascade,
    token_hash  text        not null unique,
    expires_at  timestamptz not null,
    used_at     timestamptz,
    created_at  timestamptz not null default now(),
    updated_at  timestamptz not null default now()
);

create index password_reset_tokens_user_idx on password_reset_tokens (user_id);

alter table password_reset_tokens enable row level security;
create policy password_reset_tokens_system on password_reset_tokens
    using (app.is_system()) with check (app.is_system());

-- V001's default privileges already cover new tables; this keeps the migration self-contained.
grant select, insert, update, delete on password_reset_tokens to ${app_role};
