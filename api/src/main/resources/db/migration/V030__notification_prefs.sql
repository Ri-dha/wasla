-- V030: which notices also go to a user's email (THE-22 N-03, PRD N1, FR-30, NFR-03).
--
-- One row per user and topic the user has set; no row means the email is on. In-app notices are
-- always on. A user reads and writes only their own rows.

create table notification_prefs (
    id         uuid primary key default gen_random_uuid(),
    user_id    uuid        not null references users (id) on delete cascade,
    topic      text        not null check (topic in ('applications', 'terms', 'deliverables', 'payments', 'messages')),
    email      boolean     not null,
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now(),
    constraint notification_prefs_user_topic_key unique (user_id, topic)
);

alter table notification_prefs enable row level security;

create policy notification_prefs_select on notification_prefs for select
    using (user_id = app.current_user_id() or app.is_system());
create policy notification_prefs_insert on notification_prefs for insert
    with check (user_id = app.current_user_id());
create policy notification_prefs_update on notification_prefs for update
    using (user_id = app.current_user_id())
    with check (user_id = app.current_user_id());

revoke delete on notification_prefs from ${app_role};
