-- V026: how far each side has read a deal's thread (THE-21, FR-23, NFR-03).
--
-- One row per deal and party. A user reads and writes only their own mark, on a deal they are a
-- party of. Unread for a user is every message after their mark that they did not write.

create table deal_read_marks (
    id           uuid primary key default gen_random_uuid(),
    deal_id      uuid        not null references deals (id) on delete cascade,
    user_id      uuid        not null references users (id) on delete cascade,
    last_read_at timestamptz not null,
    created_at   timestamptz not null default now(),
    updated_at   timestamptz not null default now(),
    constraint deal_read_marks_deal_user_key unique (deal_id, user_id)
);

create index deal_read_marks_user_idx on deal_read_marks (user_id);

alter table deal_read_marks enable row level security;

create policy deal_read_marks_select on deal_read_marks for select
    using (user_id = app.current_user_id() or app.is_system());
create policy deal_read_marks_insert on deal_read_marks for insert
    with check (app.is_system()
        or (user_id = app.current_user_id()
            and exists (select 1 from deals d where d.id = deal_id
                        and app.is_deal_party(d.brand_profile_id, d.creator_profile_id))));
create policy deal_read_marks_update on deal_read_marks for update
    using (user_id = app.current_user_id() or app.is_system())
    with check (app.is_system()
        or (user_id = app.current_user_id()
            and exists (select 1 from deals d where d.id = deal_id
                        and app.is_deal_party(d.brand_profile_id, d.creator_profile_id))));

revoke delete on deal_read_marks from ${app_role};
