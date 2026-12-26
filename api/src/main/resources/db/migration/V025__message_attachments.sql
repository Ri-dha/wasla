-- V025: the files attached to a message (THE-21 M-01, FR-03, FR-23, NFR-03).
--
-- Up to five files per message, each a file its author uploaded as a message attachment and
-- attached once, in the transaction that writes the message. Whoever reads the thread reads the
-- file; an admin reads a message attachment only that way, so only while the deal is disputed.

create table message_attachments (
    message_id uuid        not null references messages (id) on delete cascade,
    -- 0-based, in the order they were attached.
    position   integer     not null check (position between 0 and 4),
    file_id    uuid        not null references files (id) on delete cascade,
    created_at timestamptz not null default now(),
    primary key (message_id, position),
    constraint message_attachments_file_key unique (file_id)
);

-- The files policy reads this table, so its own policy cannot read files: this runs as the table owner.
create function app.owns_file(target uuid, wanted text) returns boolean
    language sql stable security definer
    set search_path = public, pg_temp
as $$
    select exists (select 1 from files f where f.id = target and f.owner_id = app.current_user_id() and f.purpose = wanted)
$$;

alter table message_attachments enable row level security;

-- The subquery on messages runs under its policies: whoever reads the message reads its attachments.
create policy message_attachments_select on message_attachments for select
    using (exists (select 1 from messages m where m.id = message_id));
-- xmin: the message was written by this transaction, so nothing is added to an older message.
create policy message_attachments_insert on message_attachments for insert
    with check (app.is_system()
        or (exists (select 1 from messages m where m.id = message_id and m.kind = 'USER'
                    and m.author_user_id = app.current_user_id() and m.xmin = pg_current_xact_id()::xid)
            and app.owns_file(file_id, 'MESSAGE_ATTACHMENT')));

revoke update, delete on message_attachments from ${app_role};
grant execute on function app.owns_file(uuid, text) to ${app_role};

-- As V023, plus message attachments, which an admin no longer reads just for being an admin.
drop policy files_select on files;
create policy files_select on files for select
    using (owner_id = app.current_user_id() or app.is_system()
        or (app.is_admin() and purpose <> 'MESSAGE_ATTACHMENT')
        or (purpose = 'DELIVERABLE_SCREENSHOT'
            and exists (select 1 from deliverables d where d.screenshot_file_id = files.id))
        or (purpose = 'PAYMENT_RECEIPT'
            and exists (select 1 from payments p where p.receipt_file_id = files.id))
        or (purpose = 'MESSAGE_ATTACHMENT'
            and exists (select 1 from message_attachments a where a.file_id = files.id)));
