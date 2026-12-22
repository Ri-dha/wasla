-- V020: payments (THE-18, PRD D5, FR-03, FR-19, NFR-03).
--
-- One row per payment of the locked terms, created by the database the moment a deal starts. The
-- platform only tracks status: no money moves through it. The deal's two parties and admins read
-- them. Nobody but system code writes yet: marking paid and confirming arrive with THE-20.
-- "Overdue" is never stored; it is worked out from the due date.

create table payments (
    id              uuid primary key default gen_random_uuid(),
    deal_id         uuid        not null references deals (id) on delete cascade,
    -- 1-based, in the order of the locked terms.
    sequence        integer     not null check (sequence >= 1),
    -- Whole IQD.
    amount          bigint      not null check (amount > 0),
    currency        text        not null default 'IQD' check (currency = 'IQD'),
    due_date        date        not null,
    state           text        not null default 'PENDING' check (state in ('PENDING', 'MARKED_PAID', 'CONFIRMED')),
    due_trigger     text        not null check (due_trigger in ('ON_START', 'AFTER_APPROVAL', 'ON_DATE')),
    reference       text,
    receipt_file_id uuid        references files (id) on delete set null,
    marked_paid_at  timestamptz,
    confirmed_at    timestamptz,
    created_at      timestamptz not null default now(),
    updated_at      timestamptz not null default now(),
    constraint payments_deal_sequence_key unique (deal_id, sequence)
);

-- Runs as the table owner: the party whose acceptance starts the deal cannot write these rows.
create function app.create_deal_payments() returns trigger
    language plpgsql security definer
    set search_path = public, pg_temp
as $$
begin
    insert into payments (deal_id, sequence, amount, due_date, due_trigger)
    select new.id, p.sequence, (p.item ->> 'amount')::bigint, (p.item ->> 'dueDate')::date, upper(p.item ->> 'trigger')
    from contract_terms t, jsonb_array_elements(t.payments) with ordinality as p(item, sequence)
    where t.deal_id = new.id and t.version = new.locked_version;
    return null;
end
$$;

create trigger deals_create_payments
    after update on deals
    for each row when (old.state = 'NEGOTIATING' and new.state = 'ACTIVE')
    execute function app.create_deal_payments();

alter table payments enable row level security;

-- The subquery on deals runs under its policies: whoever reads the deal reads its payments.
create policy payments_select on payments for select
    using (exists (select 1 from deals d where d.id = deal_id));
create policy payments_insert on payments for insert
    with check (app.is_system());
create policy payments_update on payments for update
    using (app.is_system()) with check (app.is_system());

grant select, insert, update on payments to ${app_role};
revoke delete on payments from ${app_role};
