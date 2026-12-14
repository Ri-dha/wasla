-- V002: a user may edit their own row, but not the columns that grant access.
--
-- The users_update policy (V001) lets a signed-in user update their own row, and row-level
-- security cannot restrict columns. Without this trigger the first profile-edit endpoint could
-- let a user make themselves ADMIN, lift their own suspension or mark their email verified
-- (FR-02, FR-03). Only an admin or system code (RlsContext.asSystem) may change these columns.

create function app.guard_user_privileges() returns trigger
    language plpgsql
as $$
begin
    if app.is_admin() or app.is_system() then
        return new;
    end if;
    if new.role is distinct from old.role
        or new.status is distinct from old.status
        or new.email_verified_at is distinct from old.email_verified_at then
        raise exception 'only an admin or the system may change a user''s role, status or email verification'
            using errcode = '42501';
    end if;
    return new;
end
$$;

create trigger users_guard_privileges
    before update on users
    for each row execute function app.guard_user_privileges();
