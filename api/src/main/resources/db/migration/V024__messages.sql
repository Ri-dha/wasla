-- V024: a deal's message thread (THE-21 M-01, PRD D6, FR-03, FR-23, NFR-03).
--
-- One row per message or system line. The deal's two parties read the thread; an admin reads it
-- only while the deal is disputed. A party adds only its own messages, as itself, while the deal
-- is negotiating, active or in review. Nobody changes or deletes a row. System lines are written
-- by system code and by the triggers of V027, never by a party.

create table messages (
    id             uuid primary key default gen_random_uuid(),
    -- Breaks ties between rows written at the same instant.
    seq            bigint      generated always as identity,
    deal_id        uuid        not null references deals (id) on delete cascade,
    kind           text        not null check (kind in ('USER', 'SYSTEM')),
    -- Always one of the deal's parties, whose account takes the deal with it.
    author_user_id uuid        references users (id) on delete cascade,
    author_party   text        check (author_party in ('BRAND', 'CREATOR')),
    body           text        not null default '' check (length(body) <= 2000),
    system_event   text        check (system_event is null or length(system_event) between 1 and 60),
    system_params  jsonb       check (system_params is null or jsonb_typeof(system_params) = 'object'),
    created_at     timestamptz not null default clock_timestamp(),
    updated_at     timestamptz not null default clock_timestamp(),
    constraint messages_user_shape check (kind <> 'USER'
        or (author_user_id is not null and author_party is not null and system_event is null and system_params is null)),
    constraint messages_system_shape check (kind <> 'SYSTEM'
        or (system_event is not null and system_params is not null and body = ''))
);

create index messages_thread_idx on messages (deal_id, created_at, seq);
-- A deal has one opening line, however often it is asked for.
create unique index messages_opening_key on messages (deal_id) where system_event = 'deal_created';

-- A message is dated by the database when it is written, whatever its writer sent.
create function app.stamp_message() returns trigger
    language plpgsql
as $$
begin
    if new.kind = 'USER' then
        new.created_at := clock_timestamp();
    end if;
    new.updated_at := new.created_at;
    return new;
end
$$;

create trigger messages_stamp
    before insert on messages
    for each row execute function app.stamp_message();

alter table messages enable row level security;

create policy messages_select on messages for select
    using (app.is_system() or exists (select 1 from deals d where d.id = deal_id
        and (app.is_deal_party(d.brand_profile_id, d.creator_profile_id)
             or (app.is_admin() and d.state = 'DISPUTED'))));
create policy messages_insert on messages for insert
    with check (app.is_system()
        or (kind = 'USER' and author_user_id = app.current_user_id()
            and exists (select 1 from deals d where d.id = deal_id
                        and d.state in ('NEGOTIATING', 'ACTIVE', 'IN_REVIEW')
                        and ((author_party = 'BRAND' and app.owns_brand_profile(d.brand_profile_id))
                             or (author_party = 'CREATOR' and app.owns_creator_profile(d.creator_profile_id))))));

revoke update, delete on messages from ${app_role};
