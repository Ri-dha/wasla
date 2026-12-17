-- V005: account review (FR-02, NFR-03). An admin checks the document attached at sign-up before
-- the account may publish or apply.

-- Accounts that exist already are approved; new ones start in review.
alter table users add column review_status text not null default 'APPROVED'
    check (review_status in ('PENDING', 'APPROVED', 'REJECTED'));
alter table users alter column review_status set default 'PENDING';
alter table users add constraint users_admin_approved
    check (role <> 'ADMIN' or review_status = 'APPROVED');

-- Replaces the V002 function: review_status joins the columns only an admin or the system may change.
create or replace function app.guard_user_privileges() returns trigger
    language plpgsql
as $$
begin
    if app.is_admin() or app.is_system() then
        return new;
    end if;
    if new.role is distinct from old.role
        or new.status is distinct from old.status
        or new.email_verified_at is distinct from old.email_verified_at
        or new.review_status is distinct from old.review_status then
        raise exception 'only an admin or the system may change a user''s role, status, email verification or review status'
            using errcode = '42501';
    end if;
    return new;
end
$$;

-- One row per upload: a new document after a rejection adds a row, so the history stays.
create table account_documents (
    id          uuid primary key default gen_random_uuid(),
    user_id     uuid        not null references users (id) on delete cascade,
    kind        text        not null check (kind in ('TRADE_LICENCE', 'NATIONAL_ID')),
    file_id     uuid        not null references files (id),
    decision    text        not null default 'PENDING' check (decision in ('PENDING', 'APPROVED', 'REJECTED')),
    note        text        check (note is null or length(note) between 1 and 1000),
    decided_by  uuid        references users (id) on delete set null,
    decided_at  timestamptz,
    created_at  timestamptz not null default now(),
    updated_at  timestamptz not null default now()
);

-- The latest document of a user.
create index account_documents_user_latest_idx on account_documents (user_id, created_at desc);
create unique index account_documents_one_pending_key on account_documents (user_id) where decision = 'PENDING';

alter table account_documents enable row level security;

-- A user reads their own rows and an admin reads all. Rows are added only by system code (sign-up
-- and the user's own re-upload, after the API has checked the caller); a decision is an update by
-- an admin. Nobody deletes.
create policy account_documents_select on account_documents for select
    using (user_id = app.current_user_id() or app.is_admin() or app.is_system());
create policy account_documents_insert on account_documents for insert
    with check (app.is_system());
create policy account_documents_update on account_documents for update
    using (app.is_admin() or app.is_system())
    with check (app.is_admin() or app.is_system());

grant select, insert, update on account_documents to ${app_role};
revoke delete on account_documents from ${app_role};
