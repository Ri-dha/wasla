-- V017: deals (THE-18 D-01, PRD D1, D7, FR-03, FR-17, FR-19, NFR-03).
--
-- One deal per accepted application or invitation. Its brand and its creator read it, an admin
-- reads all, nobody else. A party opens it in NEGOTIATING and may only move it to ACTIVE (when the
-- terms lock) or to CANCELLED. DISPUTED and the dispute columns wait for THE-23.

create table deals (
    id                   uuid primary key default gen_random_uuid(),
    campaign_id          uuid        not null references campaigns (id) on delete cascade,
    brand_profile_id     uuid        not null references brand_profiles (id) on delete cascade,
    creator_profile_id   uuid        not null references creator_profiles (id) on delete cascade,
    application_id       uuid        not null references applications (id) on delete cascade,
    state                text        not null default 'NEGOTIATING' check (state in
        ('NEGOTIATING', 'ACTIVE', 'IN_REVIEW', 'COMPLETED', 'CANCELLED', 'DISPUTED')),
    -- The newest terms version; once a version is locked no newer one is made.
    current_version      integer     not null default 1 check (current_version >= 1),
    locked_version       integer,
    started_at           timestamptz,
    completed_at         timestamptz,
    cancelled_at         timestamptz,
    dispute_reason       text,
    -- One of the two parties: a deal does not outlive either account, so this cascades like the profiles do.
    dispute_raised_by    uuid        references users (id) on delete cascade,
    dispute_raised_at    timestamptz,
    state_before_dispute text        check (state_before_dispute is null or state_before_dispute in
        ('NEGOTIATING', 'ACTIVE', 'IN_REVIEW')),
    created_at           timestamptz not null default now(),
    updated_at           timestamptz not null default now(),
    constraint deals_application_key unique (application_id),
    constraint deals_locked_is_current check (locked_version is null or locked_version = current_version),
    constraint deals_negotiating_unlocked check (state <> 'NEGOTIATING' or locked_version is null)
);

create index deals_brand_idx on deals (brand_profile_id, created_at desc);
create index deals_creator_idx on deals (creator_profile_id, created_at desc);
create index deals_campaign_idx on deals (campaign_id, state);

create function app.is_deal_party(brand_profile uuid, creator_profile uuid) returns boolean
    language sql stable
as $$
    select app.owns_brand_profile(brand_profile) or app.owns_creator_profile(creator_profile)
$$;

-- Policies cannot restrict columns or state moves, so this does.
create function app.guard_deal_update() returns trigger
    language plpgsql
as $$
declare
    changed jsonb;
begin
    if new.campaign_id is distinct from old.campaign_id
        or new.brand_profile_id is distinct from old.brand_profile_id
        or new.creator_profile_id is distinct from old.creator_profile_id
        or new.application_id is distinct from old.application_id then
        raise exception 'a deal''s campaign, brand, creator and application cannot change' using errcode = '42501';
    end if;
    if app.is_system() then
        return new;
    end if;
    if not app.is_deal_party(old.brand_profile_id, old.creator_profile_id) then
        raise exception 'only its brand or its creator may change a deal' using errcode = '42501';
    end if;
    select coalesce(jsonb_object_agg(n.key, n.value), '{}'::jsonb) into changed
    from jsonb_each(to_jsonb(new)) n
    where n.key <> 'updated_at' and n.value is distinct from to_jsonb(old) -> n.key;

    if new.state = old.state then
        if old.state <> 'NEGOTIATING' or changed - 'current_version' <> '{}'::jsonb
            or new.current_version not in (old.current_version, old.current_version + 1) then
            raise exception 'a party changes only the terms version of a deal, while it is negotiating' using errcode = '42501';
        end if;
    elsif old.state = 'NEGOTIATING' and new.state = 'CANCELLED' then
        if changed - 'state' - 'cancelled_at' <> '{}'::jsonb or new.cancelled_at is null then
            raise exception 'cancelling changes nothing but the state and its time' using errcode = '42501';
        end if;
    elsif old.state = 'NEGOTIATING' and new.state = 'ACTIVE' then
        if changed - 'state' - 'started_at' - 'locked_version' <> '{}'::jsonb
            or new.started_at is null or new.locked_version is null then
            raise exception 'a deal starts with its locked terms version and its start time, nothing else' using errcode = '42501';
        end if;
    else
        raise exception 'a party cannot move a deal from % to %', old.state, new.state using errcode = '23514';
    end if;
    return new;
end
$$;

create trigger deals_guard_update
    before update on deals
    for each row execute function app.guard_deal_update();

alter table deals enable row level security;

create policy deals_select on deals for select
    using (app.is_deal_party(brand_profile_id, creator_profile_id) or app.is_admin() or app.is_system());
-- A party opens a deal only for an accepted application between the same campaign, brand and creator.
create policy deals_insert on deals for insert
    with check (app.is_system()
        or (app.is_deal_party(brand_profile_id, creator_profile_id)
            and state = 'NEGOTIATING' and current_version = 1 and locked_version is null
            and started_at is null and completed_at is null and cancelled_at is null
            and dispute_reason is null and dispute_raised_by is null and dispute_raised_at is null
            and state_before_dispute is null
            and exists (select 1 from applications a
                        join campaigns c on c.id = a.campaign_id
                        where a.id = deals.application_id and a.state = 'ACCEPTED'
                          and a.campaign_id = deals.campaign_id
                          and a.creator_profile_id = deals.creator_profile_id
                          and c.brand_profile_id = deals.brand_profile_id)));
create policy deals_update on deals for update
    using (app.is_deal_party(brand_profile_id, creator_profile_id) or app.is_system())
    with check (app.is_deal_party(brand_profile_id, creator_profile_id) or app.is_system());

grant select, insert, update on deals to ${app_role};
revoke delete on deals from ${app_role};
grant execute on function app.is_deal_party(uuid, uuid) to ${app_role};
