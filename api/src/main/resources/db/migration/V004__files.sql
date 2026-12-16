-- V004: metadata of uploaded files; the bytes live in the object store under object_key (NFR-03).
--
-- The owner and admins may read a row. Only system code (RlsContext.asSystem) writes, after the
-- API has checked the caller, so a user can never point a row at someone else's object.

create table files (
    id            uuid primary key default gen_random_uuid(),
    owner_id      uuid        not null references users (id),
    purpose       text        not null check (purpose in (
                      'ACCOUNT_DOCUMENT', 'AVATAR', 'LOGO', 'DELIVERABLE_SCREENSHOT',
                      'PAYMENT_RECEIPT', 'MESSAGE_ATTACHMENT')),
    object_key    text        not null unique,
    original_name text        not null check (length(original_name) between 1 and 255),
    content_type  text        not null,
    size_bytes    bigint      not null check (size_bytes > 0),
    created_at    timestamptz not null default now(),
    updated_at    timestamptz not null default now()
);

create index files_owner_idx on files (owner_id);

alter table files enable row level security;

create policy files_select on files for select
    using (owner_id = app.current_user_id() or app.is_admin() or app.is_system());
create policy files_insert on files for insert
    with check (app.is_system());
create policy files_update on files for update
    using (app.is_system()) with check (app.is_system());
create policy files_delete on files for delete
    using (app.is_system());

grant select, insert, update, delete on files to ${app_role};
