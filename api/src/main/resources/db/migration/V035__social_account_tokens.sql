-- V035: the platform tokens of a connected account (THE-24 ST-01, ST-02, NFR-04, NFR-03).
--
-- Kept apart from social_accounts so that no policy a creator, a brand or an admin reads through
-- ever reaches a token. Each value is encrypted by the API (TokenCipher) before it is stored.
-- Only system code reads or writes a row; removing the account removes it.

create table social_account_tokens (
    id            uuid primary key default gen_random_uuid(),
    account_id    uuid        not null unique references social_accounts (id) on delete cascade,
    access_token  text        not null,
    refresh_token text,
    expires_at    timestamptz,
    created_at    timestamptz not null default now(),
    updated_at    timestamptz not null default now()
);

alter table social_account_tokens enable row level security;

create policy social_account_tokens_system on social_account_tokens for all
    using (app.is_system())
    with check (app.is_system());
