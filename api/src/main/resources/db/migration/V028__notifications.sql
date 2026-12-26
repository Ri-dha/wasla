-- V028: in-app notifications (THE-22 N-01, PRD N1, FR-30, NFR-03).
--
-- One row per notice. A user reads their own and may only mark them read. Rows are written by
-- the triggers of V029 and by system code, never by a user; nobody deletes one.
--
-- email_state says what became of the notice's email:
--   PENDING  still to send              SENDING  claimed by a sender (retried when it stays so)
--   HELD     waits for a grouped email  SENT     handed to the mail provider
--   OFF      the user turned it off     NONE     this notice has no email of its own
--   FAILED   given up after retries

create table notifications (
    id                uuid primary key default gen_random_uuid(),
    user_id           uuid        not null references users (id) on delete cascade,
    kind              text        not null check (length(kind) between 1 and 60),
    -- actorName, campaignTitle, amount, count, detail and what a kind adds.
    params            jsonb       not null default '{}'::jsonb check (jsonb_typeof(params) = 'object'),
    campaign_id       uuid        references campaigns (id) on delete cascade,
    application_id    uuid        references applications (id) on delete cascade,
    deal_id           uuid        references deals (id) on delete cascade,
    payment_id        uuid        references payments (id) on delete cascade,
    deliverable_id    uuid        references deliverables (id) on delete cascade,
    read_at           timestamptz,
    -- When what it tells of last happened; a thread's notice moves with each new message.
    event_at          timestamptz not null default clock_timestamp(),
    email_state       text        not null default 'PENDING' check (email_state in
        ('PENDING', 'SENDING', 'HELD', 'SENT', 'OFF', 'NONE', 'FAILED')),
    email_attempts    integer     not null default 0,
    email_attempt_at  timestamptz,
    email_sent_at     timestamptz,
    created_at        timestamptz not null default clock_timestamp(),
    updated_at        timestamptz not null default clock_timestamp()
);

create index notifications_user_idx on notifications (user_id, event_at desc, id);
create index notifications_unread_idx on notifications (user_id) where read_at is null;
create index notifications_email_idx on notifications (email_state, event_at)
    where email_state in ('PENDING', 'SENDING', 'HELD');
-- A thread has one unread notice per reader; each new message updates it.
create unique index notifications_thread_unread_key on notifications (user_id, deal_id)
    where kind = 'message_received' and read_at is null;

-- Policies cannot restrict columns: a user sets read_at once and changes nothing else. The
-- triggers of V029 run as the table owner and are not held to this.
create function app.guard_notification_update() returns trigger
    language plpgsql
as $$
begin
    if app.is_system() or current_user <> '${app_role}' then
        return new;
    end if;
    if old.read_at is not null
        or to_jsonb(new) - 'read_at' - 'updated_at' is distinct from to_jsonb(old) - 'read_at' - 'updated_at' then
        raise exception 'a notification is only marked read, once' using errcode = '42501';
    end if;
    return new;
end
$$;

create trigger notifications_guard_update
    before update on notifications
    for each row execute function app.guard_notification_update();

alter table notifications enable row level security;

create policy notifications_select on notifications for select
    using (user_id = app.current_user_id() or app.is_system());
create policy notifications_insert on notifications for insert
    with check (app.is_system());
create policy notifications_update on notifications for update
    using (user_id = app.current_user_id() or app.is_system())
    with check (user_id = app.current_user_id() or app.is_system());

revoke delete on notifications from ${app_role};
