-- V037: the "state" of a platform sign-in in progress (THE-24 ST-06, FR-28, NFR-03).
--
-- A creator who starts connecting is sent to the platform with a random state; only its SHA-256
-- is kept. The platform sends them back with it: the row must be theirs, for that platform, not
-- used and not expired. account_id is set when an existing account is being reconnected. Only
-- system code touches the table.

create table social_connect_states (
    id         uuid primary key default gen_random_uuid(),
    state_hash text        not null unique,
    user_id    uuid        not null references users (id) on delete cascade,
    platform   text        not null check (platform in ('INSTAGRAM', 'TIKTOK', 'YOUTUBE')),
    account_id uuid        references social_accounts (id) on delete cascade,
    expires_at timestamptz not null,
    used_at    timestamptz,
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now()
);

create index social_connect_states_expires_idx on social_connect_states (expires_at);

alter table social_connect_states enable row level security;

create policy social_connect_states_system on social_connect_states for all
    using (app.is_system())
    with check (app.is_system());
