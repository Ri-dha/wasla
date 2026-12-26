-- V032: Settings and deleting an account (THE-38 N-08, N-11, PRD Privacy, NFR-06, FR-03, NFR-03).
--
-- A deleted account keeps its users row: the profiles, campaigns, applications and deals of the
-- other side hang off it by cascade. The row is emptied in place instead (status DELETED), and the
-- person's name is copied onto their deals, which by then are all completed or cancelled.

alter table users drop constraint users_status_check;
alter table users add constraint users_status_check check (status in ('ACTIVE', 'SUSPENDED', 'DELETED'));

alter table users
    add column password_changed_at      timestamptz,
    add column deleted_at               timestamptz,
    -- An email change waits here until the link sent to the new address is used.
    add column pending_email            text,
    add column pending_email_token_hash text,
    add column pending_email_expires_at timestamptz;

update users set password_changed_at = created_at;
alter table users alter column password_changed_at set default now();
alter table users alter column password_changed_at set not null;

alter table users
    add constraint users_deleted_at check ((status = 'DELETED') = (deleted_at is not null)),
    add constraint users_pending_email_whole check (
        (pending_email is null and pending_email_token_hash is null and pending_email_expires_at is null)
        or (pending_email is not null and pending_email_token_hash is not null and pending_email_expires_at is not null));

create unique index users_pending_email_token_key on users (pending_email_token_hash)
    where pending_email_token_hash is not null;

-- As V005, plus the address, the password and the deletion: a user changes those only through the
-- API's own checks (the current password, the emailed link), which run as system code.
create or replace function app.guard_user_privileges() returns trigger
    language plpgsql
as $$
begin
    if app.is_admin() or app.is_system() then
        return new;
    end if;
    if new.role is distinct from old.role
        or new.status is distinct from old.status
        or new.email_verified_at is distinct from old.email_verified_at
        or new.review_status is distinct from old.review_status
        or new.email is distinct from old.email
        or new.password_hash is distinct from old.password_hash
        or new.password_changed_at is distinct from old.password_changed_at
        or new.deleted_at is distinct from old.deleted_at
        or new.pending_email is distinct from old.pending_email
        or new.pending_email_token_hash is distinct from old.pending_email_token_hash
        or new.pending_email_expires_at is distinct from old.pending_email_expires_at then
        raise exception 'only an admin or the system may change a user''s role, status, review, address or password'
            using errcode = '42501';
    end if;
    return new;
end
$$;

alter table brand_profiles add column deleted boolean not null default false;
alter table creator_profiles add column deleted boolean not null default false;

-- The name each side had when its account was deleted; null while the account exists.
alter table deals
    add column kept_brand_name   text,
    add column kept_creator_name text;

-- As V008, but an emptied profile gives up its handle, which was made from the person's name.
create or replace function app.guard_creator_profile_identity() returns trigger
    language plpgsql
as $$
begin
    if new.user_id is distinct from old.user_id then
        raise exception 'a creator profile''s handle and owner cannot change' using errcode = '42501';
    end if;
    if new.public_handle is distinct from old.public_handle and not (app.is_system() and new.deleted) then
        raise exception 'a creator profile''s handle and owner cannot change' using errcode = '42501';
    end if;
    if new.deleted is distinct from old.deleted and not app.is_system() then
        raise exception 'only the system marks a profile deleted' using errcode = '42501';
    end if;
    return new;
end
$$;

create function app.guard_brand_profile_deleted() returns trigger
    language plpgsql
as $$
begin
    if new.deleted is distinct from old.deleted and not app.is_system() then
        raise exception 'only the system marks a profile deleted' using errcode = '42501';
    end if;
    return new;
end
$$;

create trigger brand_profiles_guard_deleted
    before update on brand_profiles
    for each row execute function app.guard_brand_profile_deleted();

-- What deleting the account would close, and the deals that block it.
create function app.account_closures(target uuid) returns jsonb
    language sql stable security definer
    set search_path = public, pg_temp
as $$
    with brand as (select id from brand_profiles where user_id = target),
         creator as (select id from creator_profiles where user_id = target),
         mine as (select c.id, c.state from campaigns c where c.brand_profile_id in (select id from brand))
    select jsonb_build_object(
        'activeDeals', (select count(*) from deals d
                        where (d.brand_profile_id in (select id from brand) or d.creator_profile_id in (select id from creator))
                          and d.state in ('NEGOTIATING', 'ACTIVE', 'IN_REVIEW', 'DISPUTED')),
        'openCampaigns', (select count(*) from mine where state = 'OPEN'),
        'draftCampaigns', (select count(*) from mine where state = 'DRAFT'),
        'applicantsToReject', (select count(*) from applications a
                               where a.campaign_id in (select id from mine) and a.state in ('APPLIED', 'SHORTLISTED')),
        'invitationsToWithdraw', (select count(*) from applications a
                                  where a.campaign_id in (select id from mine) and a.state = 'INVITED'),
        'applicationsToWithdraw', (select count(*) from applications a
                                   where a.creator_profile_id in (select id from creator) and a.state in ('APPLIED', 'SHORTLISTED')),
        'invitationsToDecline', (select count(*) from applications a
                                 where a.creator_profile_id in (select id from creator) and a.state = 'INVITED'))
    where target = app.current_user_id() or app.is_system()
$$;

-- Empties an account in place and answers with the object keys of the files it removed, for the
-- API to delete from the object store once this commits. Runs as the table owner inside a system
-- transaction: it deletes rows no policy lets the API delete.
create function app.empty_account(target uuid) returns text[]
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
    delete from rate_cards where creator_profile_id = creator;
    delete from creator_profile_niches where creator_profile_id = creator;
    delete from creator_profile_languages where creator_profile_id = creator;
    update creator_profiles
    set deleted = true, display_name = 'Deleted account', person_name = null, photo_file_id = null, bio = null,
        city_id = null, public_profile_enabled = false,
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

revoke all on function app.empty_account(uuid), app.account_closures(uuid) from public;
grant execute on function app.empty_account(uuid), app.account_closures(uuid) to ${app_role};
