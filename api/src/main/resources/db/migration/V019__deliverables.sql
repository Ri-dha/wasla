-- V019: deliverables (THE-18, PRD D3, FR-03, FR-19, NFR-03).
--
-- One row per deliverable of the locked terms, created by the database the moment a deal starts.
-- The deal's two parties and admins read them. Nobody but system code writes yet: submitting and
-- approving arrive with THE-19.

create table deliverables (
    id                 uuid primary key default gen_random_uuid(),
    deal_id            uuid        not null references deals (id) on delete cascade,
    -- 1-based, in the order of the locked terms.
    position           integer     not null check (position >= 1),
    title              text        not null check (length(title) between 1 and 200),
    type               text        not null check (type in ('POST', 'REEL', 'STORY', 'VIDEO')),
    platform           text        not null check (platform in ('INSTAGRAM', 'TIKTOK', 'YOUTUBE')),
    due_date           date        not null,
    state              text        not null default 'TODO' check (state in
        ('TODO', 'SUBMITTED', 'CHANGES_REQUESTED', 'APPROVED')),
    post_url           text,
    screenshot_file_id uuid        references files (id) on delete set null,
    submitted_at       timestamptz,
    approved_at        timestamptz,
    change_note        text,
    created_at         timestamptz not null default now(),
    updated_at         timestamptz not null default now(),
    constraint deliverables_deal_position_key unique (deal_id, position)
);

-- Runs as the table owner: the party whose acceptance starts the deal cannot write these rows.
create function app.create_deal_deliverables() returns trigger
    language plpgsql security definer
    set search_path = public, pg_temp
as $$
begin
    insert into deliverables (deal_id, position, title, type, platform, due_date)
    select new.id, d.position, d.item ->> 'title', upper(d.item ->> 'type'), upper(d.item ->> 'platform'),
           (d.item ->> 'dueDate')::date
    from contract_terms t, jsonb_array_elements(t.deliverables) with ordinality as d(item, position)
    where t.deal_id = new.id and t.version = new.locked_version;
    return null;
end
$$;

create trigger deals_create_deliverables
    after update on deals
    for each row when (old.state = 'NEGOTIATING' and new.state = 'ACTIVE')
    execute function app.create_deal_deliverables();

alter table deliverables enable row level security;

-- The subquery on deals runs under its policies: whoever reads the deal reads its deliverables.
create policy deliverables_select on deliverables for select
    using (exists (select 1 from deals d where d.id = deal_id));
create policy deliverables_insert on deliverables for insert
    with check (app.is_system());
create policy deliverables_update on deliverables for update
    using (app.is_system()) with check (app.is_system());

grant select, insert, update on deliverables to ${app_role};
revoke delete on deliverables from ${app_role};
