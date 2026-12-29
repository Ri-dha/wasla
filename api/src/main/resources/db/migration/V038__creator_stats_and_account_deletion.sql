-- V038: what search and lists need of a creator's stats, the notice of a lost connection, and
-- account deletion (THE-24 ST-04, ST-05, ST-09, FR-07, FR-15, FR-16, FR-29, NFR-06).

-- verified (FR-07): at least one connected account synced in the last 7 days. top_followers and
-- top_engagement: the numbers of the connected account with the most followers. accounts_lost:
-- the creator has accounts and every one is disconnected, which hides them from search until they
-- reconnect. All four are worked out by system code (StatsDerived) on connect, sync and
-- disconnect, and verified by the daily job as well.
alter table creator_profiles
    add column verified       boolean not null default false,
    add column top_followers  bigint,
    add column top_engagement numeric(7, 1),
    add column accounts_lost  boolean not null default false;

-- A creator updates their own profile row, and policies cannot restrict columns.
create function app.guard_creator_profile_stats() returns trigger
    language plpgsql
as $$
begin
    if app.is_system() or current_user <> '${app_role}' then
        return new;
    end if;
    if new.verified is distinct from old.verified
        or new.top_followers is distinct from old.top_followers
        or new.top_engagement is distinct from old.top_engagement
        or new.accounts_lost is distinct from old.accounts_lost then
        raise exception 'only the system sets a creator''s verified mark and stats' using errcode = '42501';
    end if;
    return new;
end
$$;

create trigger creator_profiles_guard_stats
    before update on creator_profiles
    for each row execute function app.guard_creator_profile_stats();

-- Search ranks verified creators first, then newest.
create index creator_profiles_visible_verified_idx on creator_profiles (verified desc, created_at desc, id)
    where account_visible;
create index social_accounts_followers_idx on social_accounts (platform, followers desc) where status = 'CONNECTED';

-- FR-29: the platform refused the account's token. The creator is told; detail is the platform.
create function app.social_account_disconnected(target uuid) returns void
    language plpgsql security definer
    set search_path = public, pg_temp
as $$
declare
    account social_accounts%rowtype;
    owner_id uuid;
begin
    if not app.is_system() then
        raise exception 'only system code tells of a lost connection' using errcode = '42501';
    end if;
    select * into account from social_accounts where id = target;
    if not found then
        return;
    end if;
    select p.user_id into owner_id from creator_profiles p where p.id = account.creator_profile_id;
    perform app.notify(owner_id, 'platform_disconnected', jsonb_build_object('detail', lower(account.platform)));
end
$$;

revoke all on function app.social_account_disconnected(uuid) from public;
grant execute on function app.social_account_disconnected(uuid) to ${app_role};

-- As V032, and the creator's accounts go too, with their tokens and snapshots.
create or replace function app.empty_account(target uuid) returns text[]
    language plpgsql security definer
    set search_path = public, pg_temp
as $$
declare
    account users%rowtype;
    brand uuid;
    creator uuid;
    keys text[];
begin
    if not app.is_system() then
        raise exception 'only system code empties an account' using errcode = '42501';
    end if;
    select * into account from users where id = target for update;
    if not found or account.status = 'DELETED' or account.role = 'ADMIN' then
        raise exception 'this account cannot be deleted' using errcode = '42501';
    end if;
    select id into brand from brand_profiles where user_id = target;
    select id into creator from creator_profiles where user_id = target;

    -- The name leaves the notices other people already have, except those of a deal.
    update notifications n set params = n.params - 'actorName'
    where n.user_id <> target and n.deal_id is null and n.params ? 'actorName'
      and (n.campaign_id in (select c.id from campaigns c where c.brand_profile_id = brand)
           or n.application_id in (select a.id from applications a where a.creator_profile_id = creator));

    -- What is still open closes, while the names are still there for the notices this sends.
    with moved as (
        update applications a set state = 'REJECTED', decided_at = now(), updated_at = now()
        where a.state in ('APPLIED', 'SHORTLISTED')
          and a.campaign_id in (select c.id from campaigns c where c.brand_profile_id = brand)
        returning a.id)
    insert into audit_log (actor_id, entity_type, entity_id, action, from_state, to_state)
    select target, 'application', id, 'rejected_on_account_deletion', null, 'REJECTED' from moved;

    -- An invitation the brand sent has no state of its own for "withdrawn": it ends as declined, so
    -- it leaves the creator's list. The notice of it goes to this account and is deleted below.
    with moved as (
        update applications a set state = 'DECLINED', decided_at = now(), updated_at = now()
        where a.state = 'INVITED'
          and a.campaign_id in (select c.id from campaigns c where c.brand_profile_id = brand)
        returning a.id)
    insert into audit_log (actor_id, entity_type, entity_id, action, from_state, to_state)
    select target, 'application', id, 'invitation_withdrawn_on_account_deletion', 'INVITED', 'DECLINED' from moved;

    with moved as (
        update campaigns c set state = 'CLOSED', closed_at = now(), updated_at = now()
        where c.brand_profile_id = brand and c.state = 'OPEN'
        returning c.id)
    insert into audit_log (actor_id, entity_type, entity_id, action, from_state, to_state)
    select target, 'campaign', id, 'closed_on_account_deletion', 'OPEN', 'CLOSED' from moved;

    with moved as (
        update campaigns c set state = 'COMPLETED', updated_at = now()
        where c.brand_profile_id = brand and c.state = 'CLOSED'
          and exists (select 1 from deals d where d.campaign_id = c.id)
          and not exists (select 1 from deals d where d.campaign_id = c.id and d.state not in ('COMPLETED', 'CANCELLED'))
        returning c.id)
    insert into audit_log (actor_id, entity_type, entity_id, action, from_state, to_state)
    select null, 'campaign', id, 'completed', 'CLOSED', 'COMPLETED' from moved;

    delete from campaigns c where c.brand_profile_id = brand and c.state = 'DRAFT';

    with moved as (
        update applications a set state = 'WITHDRAWN', decided_at = now(), updated_at = now()
        where a.creator_profile_id = creator and a.state in ('APPLIED', 'SHORTLISTED')
        returning a.id)
    insert into audit_log (actor_id, entity_type, entity_id, action, from_state, to_state)
    select target, 'application', id, 'withdrawn_on_account_deletion', null, 'WITHDRAWN' from moved;

    with moved as (
        update applications a set state = 'DECLINED', decided_at = now(), updated_at = now()
        where a.creator_profile_id = creator and a.state = 'INVITED'
        returning a.id)
    insert into audit_log (actor_id, entity_type, entity_id, action, from_state, to_state)
    select target, 'application', id, 'invitation_declined_on_account_deletion', 'INVITED', 'DECLINED' from moved;

    -- Checked after the closures: an acceptance that slipped in before them has opened a deal.
    if exists (select 1 from deals d
               where (d.brand_profile_id = brand or d.creator_profile_id = creator)
                 and d.state in ('NEGOTIATING', 'ACTIVE', 'IN_REVIEW', 'DISPUTED')) then
        raise exception 'an account with a deal in progress cannot be deleted' using errcode = '23514';
    end if;

    update deals d set kept_brand_name = b.name from brand_profiles b where b.id = brand and d.brand_profile_id = brand;
    update deals d set kept_creator_name = p.display_name from creator_profiles p
    where p.id = creator and d.creator_profile_id = creator;

    delete from saved_creators where brand_profile_id = brand or creator_profile_id = creator;
    -- Cascades to the tokens, the snapshots and any sign-in in progress.
    delete from social_accounts where creator_profile_id = creator;
    delete from social_connect_states where user_id = target;
    delete from rate_cards where creator_profile_id = creator;
    delete from creator_profile_niches where creator_profile_id = creator;
    delete from creator_profile_languages where creator_profile_id = creator;
    update creator_profiles
    set deleted = true, display_name = 'Deleted account', person_name = null, photo_file_id = null, bio = null,
        city_id = null, public_profile_enabled = false,
        verified = false, top_followers = null, top_engagement = null, accounts_lost = false,
        public_handle = 'deleted-' || replace(id::text, '-', ''), updated_at = now()
    where id = creator;
    update brand_profiles
    set deleted = true, name = 'Deleted account', contact_name = null, logo_file_id = null, website = null,
        industry_id = null, city_id = null, description = null, updated_at = now()
    where id = brand;

    delete from account_documents where user_id = target;
    -- Files nothing of a deal holds: the picture, the document, and uploads never attached.
    with gone as (
        delete from files f
        where f.owner_id = target
          and not exists (select 1 from deliverables d where d.screenshot_file_id = f.id)
          and not exists (select 1 from payments p where p.receipt_file_id = f.id)
          and not exists (select 1 from message_attachments m where m.file_id = f.id)
        returning f.object_key)
    select coalesce(array_agg(object_key), '{}') into keys from gone;

    delete from refresh_tokens where user_id = target;
    delete from email_verification_tokens where user_id = target;
    delete from password_reset_tokens where user_id = target;
    delete from notification_prefs where user_id = target;
    delete from notifications where user_id = target;
    delete from deal_read_marks where user_id = target;

    update users
    set status = 'DELETED', deleted_at = now(), email = 'deleted-' || id || '@deleted.wasla.invalid',
        password_hash = null, display_name = 'Deleted account', email_verified_at = null,
        pending_email = null, pending_email_token_hash = null, pending_email_expires_at = null, updated_at = now()
    where id = target;

    return keys;
end
$$;
