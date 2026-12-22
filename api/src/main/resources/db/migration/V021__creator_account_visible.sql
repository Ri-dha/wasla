-- Creator visibility as a column (THE-17 S-02, NFR-02).
--
-- creator_profiles_select called app.is_visible_account(user_id) for every row, and the policies of
-- niches, languages and rate cards call it again through creator_profiles. account_visible holds
-- the same answer, so the policy reads a column. Two triggers keep it true: one sets it whenever a
-- profile row is written, so its owner cannot choose the value; one follows the account's status
-- and review status.

alter table creator_profiles add column account_visible boolean not null default false;

create function app.set_creator_account_visible() returns trigger
    language plpgsql
as $$
begin
    new.account_visible := app.is_visible_account(new.user_id);
    return new;
end
$$;

create trigger creator_profiles_account_visible
    before insert or update on creator_profiles
    for each row execute function app.set_creator_account_visible();

create function app.sync_creator_account_visible() returns trigger
    language plpgsql security definer
    set search_path = public, pg_temp
as $$
begin
    update creator_profiles
    set account_visible = (new.status = 'ACTIVE' and new.review_status = 'APPROVED')
    where user_id = new.id;
    return null;
end
$$;

create trigger users_sync_creator_account_visible
    after update of status, review_status on users
    for each row
    when (old.status is distinct from new.status or old.review_status is distinct from new.review_status)
    execute function app.sync_creator_account_visible();

update creator_profiles set account_visible = app.is_visible_account(user_id);

drop policy creator_profiles_select on creator_profiles;
create policy creator_profiles_select on creator_profiles for select
    using (user_id = app.current_user_id() or app.is_admin() or app.is_system()
        or (app.current_user_id() is not null and account_visible));

create index creator_profiles_visible_newest_idx on creator_profiles (created_at desc, id) where account_visible;
