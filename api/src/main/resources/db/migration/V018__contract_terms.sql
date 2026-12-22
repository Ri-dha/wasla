-- V018: contract terms (THE-18 D-02, PRD D2, FR-03, FR-18, FR-19, NFR-03).
--
-- One row per deal and version. A version's content never changes: an edit adds the next version,
-- accepted by its editor. Each party sets only its own acceptance, on the newest version of a
-- negotiating deal; the second acceptance locks the version, and a locked row never changes again.

create table contract_terms (
    id                     uuid primary key default gen_random_uuid(),
    deal_id                uuid        not null references deals (id) on delete cascade,
    version                integer     not null check (version >= 1),
    -- [{title, type, platform, dueDate}]
    deliverables           jsonb       not null check (jsonb_typeof(deliverables) = 'array' and jsonb_array_length(deliverables) >= 1),
    -- [{trigger, amount, dueDate}]; the amounts add up to the price.
    payments               jsonb       not null check (jsonb_typeof(payments) = 'array' and jsonb_array_length(payments) >= 1),
    -- Whole IQD.
    price                  bigint      not null check (price > 0),
    revisions              integer     not null check (revisions between 0 and 5),
    usage_rights           text        not null check (usage_rights in ('ORGANIC_REPOST_3M', 'PAID_ADS_3M', 'CREATOR_ONLY')),
    edited_by              text        not null check (edited_by in ('SYSTEM', 'BRAND', 'CREATOR')),
    -- Always one of the deal's parties, whose account takes the deal with it. "Set null" would be an
    -- update, which the guard below refuses.
    edited_by_user_id      uuid        references users (id) on delete cascade,
    accepted_by_brand_at   timestamptz,
    accepted_by_creator_at timestamptz,
    locked_at              timestamptz,
    created_at             timestamptz not null default now(),
    updated_at             timestamptz not null default now(),
    constraint contract_terms_deal_version_key unique (deal_id, version),
    constraint contract_terms_locked_when_both_accepted check
        ((locked_at is not null) = (accepted_by_brand_at is not null and accepted_by_creator_at is not null))
);

create function app.guard_contract_terms_insert() returns trigger
    language plpgsql
as $$
declare
    deal deals%rowtype;
    newest integer;
begin
    select coalesce(max(t.version), 0) into newest from contract_terms t where t.deal_id = new.deal_id;
    if new.version <> newest + 1 then
        raise exception 'terms versions are numbered one after another' using errcode = '23514';
    end if;
    if app.is_system() then
        return new;
    end if;
    select * into deal from deals d where d.id = new.deal_id;
    if not found or not app.is_deal_party(deal.brand_profile_id, deal.creator_profile_id) then
        raise exception 'only the deal''s brand or creator may add terms' using errcode = '42501';
    end if;
    if deal.state <> 'NEGOTIATING' or new.locked_at is not null then
        raise exception 'terms are added unlocked, while the deal is negotiating' using errcode = '23514';
    end if;
    if new.version = 1 then
        if new.edited_by <> 'SYSTEM' or new.edited_by_user_id is not null
            or new.accepted_by_brand_at is not null or new.accepted_by_creator_at is not null then
            raise exception 'the first terms are the system''s draft, accepted by nobody' using errcode = '42501';
        end if;
    elsif app.owns_brand_profile(deal.brand_profile_id) then
        if new.edited_by <> 'BRAND' or new.edited_by_user_id is distinct from app.current_user_id()
            or new.accepted_by_brand_at is null or new.accepted_by_creator_at is not null then
            raise exception 'a new version is accepted by its editor and nobody else' using errcode = '42501';
        end if;
    else
        if new.edited_by <> 'CREATOR' or new.edited_by_user_id is distinct from app.current_user_id()
            or new.accepted_by_creator_at is null or new.accepted_by_brand_at is not null then
            raise exception 'a new version is accepted by its editor and nobody else' using errcode = '42501';
        end if;
    end if;
    return new;
end
$$;

create trigger contract_terms_guard_insert
    before insert on contract_terms
    for each row execute function app.guard_contract_terms_insert();

-- Holds for everyone, system code included: a locked version is the contract.
create function app.guard_contract_terms_update() returns trigger
    language plpgsql
as $$
declare
    deal deals%rowtype;
    kept constant text[] := array['accepted_by_brand_at', 'accepted_by_creator_at', 'locked_at', 'updated_at'];
begin
    if old.locked_at is not null then
        raise exception 'locked terms never change' using errcode = '42501';
    end if;
    if to_jsonb(new) - kept is distinct from to_jsonb(old) - kept then
        raise exception 'a terms version''s content never changes; an edit makes a new version' using errcode = '42501';
    end if;
    if app.is_system() then
        return new;
    end if;
    select * into deal from deals d where d.id = old.deal_id;
    if not found or not app.is_deal_party(deal.brand_profile_id, deal.creator_profile_id) then
        raise exception 'only the deal''s brand or creator may accept its terms' using errcode = '42501';
    end if;
    if deal.state <> 'NEGOTIATING' or old.version <> deal.current_version then
        raise exception 'only the newest terms of a negotiating deal are accepted' using errcode = '23514';
    end if;
    if app.owns_brand_profile(deal.brand_profile_id) then
        if new.accepted_by_creator_at is distinct from old.accepted_by_creator_at
            or (old.accepted_by_brand_at is not null and new.accepted_by_brand_at is distinct from old.accepted_by_brand_at) then
            raise exception 'a party sets only its own acceptance, once' using errcode = '42501';
        end if;
    else
        if new.accepted_by_brand_at is distinct from old.accepted_by_brand_at
            or (old.accepted_by_creator_at is not null and new.accepted_by_creator_at is distinct from old.accepted_by_creator_at) then
            raise exception 'a party sets only its own acceptance, once' using errcode = '42501';
        end if;
    end if;
    return new;
end
$$;

create trigger contract_terms_guard_update
    before update on contract_terms
    for each row execute function app.guard_contract_terms_update();

-- What V017's guard could not check before this table existed: a party points a deal only at
-- terms that exist, and starts it only on a locked version.
create function app.guard_deal_terms() returns trigger
    language plpgsql
as $$
begin
    if app.is_system() then
        return new;
    end if;
    if new.current_version is distinct from old.current_version and not exists
        (select 1 from contract_terms t where t.deal_id = new.id and t.version = new.current_version) then
        raise exception 'a deal''s terms version must exist' using errcode = '23514';
    end if;
    if new.state = 'ACTIVE' and old.state = 'NEGOTIATING' and not exists
        (select 1 from contract_terms t
         where t.deal_id = new.id and t.version = new.locked_version and t.locked_at is not null) then
        raise exception 'a deal starts only when both sides accepted its newest terms' using errcode = '23514';
    end if;
    return new;
end
$$;

-- Named to run after deals_guard_update: triggers on one event fire in name order.
create trigger deals_require_terms
    before update on deals
    for each row execute function app.guard_deal_terms();

alter table contract_terms enable row level security;

-- The subquery on deals runs under its policies: whoever reads the deal reads its terms.
create policy contract_terms_select on contract_terms for select
    using (exists (select 1 from deals d where d.id = deal_id));
create policy contract_terms_insert on contract_terms for insert
    with check (app.is_system() or exists (select 1 from deals d where d.id = deal_id
        and d.state = 'NEGOTIATING' and app.is_deal_party(d.brand_profile_id, d.creator_profile_id)));
create policy contract_terms_update on contract_terms for update
    using (app.is_system() or exists (select 1 from deals d where d.id = deal_id
        and app.is_deal_party(d.brand_profile_id, d.creator_profile_id)))
    with check (app.is_system() or exists (select 1 from deals d where d.id = deal_id
        and app.is_deal_party(d.brand_profile_id, d.creator_profile_id)));

grant select, insert, update on contract_terms to ${app_role};
revoke delete on contract_terms from ${app_role};
