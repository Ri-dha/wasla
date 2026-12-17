-- V008: creator profiles with their niches and languages (THE-13 P-05, FR-05, FR-03, NFR-03).
--
-- The owner reads and updates their own profile and an admin reads all. Any other signed-in user
-- reads a profile only while its account is active and approved. A request with no user reads
-- nothing; the public page reads as system after its own checks. Rows are added by system code.

-- A policy on another table cannot read users as the caller: users_select hides other people's
-- rows. This runs as the table owner and gives back one boolean, nothing else of the row.
create function app.is_visible_account(account_id uuid) returns boolean
    language sql stable security definer
    set search_path = public, pg_temp
as $$
    select exists (select 1 from users
                   where id = account_id and status = 'ACTIVE' and review_status = 'APPROVED')
$$;

create table creator_profiles (
    id                     uuid primary key default gen_random_uuid(),
    user_id                uuid        not null unique references users (id) on delete cascade,
    display_name           text        not null check (length(display_name) between 1 and 120),
    person_name            text        check (person_name is null or length(person_name) between 1 and 120),
    photo_file_id          uuid        references files (id),
    bio                    text        check (bio is null or length(bio) between 1 and 600),
    country                text        not null default 'IQ',
    city_id                text        references cities (id),
    public_handle          text        not null unique check (public_handle ~ '^[a-z0-9-]{3,40}$'),
    public_profile_enabled boolean     not null default true,
    created_at             timestamptz not null default now(),
    updated_at             timestamptz not null default now()
);

-- The slug of a name: lower-case ASCII letters and digits, every other run one hyphen. A name with
-- no Latin letter (Arabic, Kurdish) becomes 'creator'. A clash or a reserved word gets -2, -3, ...
create function app.new_creator_handle(name text) returns text
    language plpgsql security definer
    set search_path = public, pg_temp
as $$
declare
    base      text := trim(both '-' from regexp_replace(lower(coalesce(name, '')), '[^a-z0-9]+', '-', 'g'));
    candidate text;
    n         integer := 1;
begin
    if base !~ '[a-z]' then
        base := 'creator';
    end if;
    base := trim(both '-' from left(base, 32));
    if length(base) < 3 then
        base := 'creator-' || base;
    end if;
    -- Two sign-ups with the same name wait for each other instead of taking the same handle.
    perform pg_advisory_xact_lock(hashtext('wasla.creator_handle'));
    candidate := base;
    while candidate in ('admin', 'api', 'me', 'new', 'search', 'edit', 'creators', 'brand', 'brands',
                        'public', 'profile', 'settings', 'login', 'signup', 'wasla', 'null', 'undefined')
        or exists (select 1 from creator_profiles where public_handle = candidate) loop
        n := n + 1;
        candidate := base || '-' || n;
    end loop;
    return candidate;
end
$$;

-- The handle is given once at sign-up and never changes.
create function app.guard_creator_profile_identity() returns trigger
    language plpgsql
as $$
begin
    if new.public_handle is distinct from old.public_handle or new.user_id is distinct from old.user_id then
        raise exception 'a creator profile''s handle and owner cannot change' using errcode = '42501';
    end if;
    return new;
end
$$;

create trigger creator_profiles_guard_identity
    before update on creator_profiles
    for each row execute function app.guard_creator_profile_identity();

alter table creator_profiles enable row level security;

create policy creator_profiles_select on creator_profiles for select
    using (user_id = app.current_user_id() or app.is_admin() or app.is_system()
        or (app.current_user_id() is not null and app.is_visible_account(user_id)));
create policy creator_profiles_insert on creator_profiles for insert
    with check (app.is_system());
create policy creator_profiles_update on creator_profiles for update
    using (user_id = app.current_user_id() or app.is_system())
    with check (user_id = app.current_user_id() or app.is_system());
create policy creator_profiles_delete on creator_profiles for delete
    using (app.is_system());

-- At most 3 niches: positions 0 to 2, one row each.
create table creator_profile_niches (
    creator_profile_id uuid        not null references creator_profiles (id) on delete cascade,
    position           integer     not null check (position between 0 and 2),
    niche_id           text        not null references niches (id),
    created_at         timestamptz not null default now(),
    primary key (creator_profile_id, position),
    constraint creator_profile_niches_distinct unique (creator_profile_id, niche_id) deferrable initially deferred
);

create table creator_profile_languages (
    creator_profile_id uuid        not null references creator_profiles (id) on delete cascade,
    language_id        text        not null references languages (id),
    created_at         timestamptz not null default now(),
    primary key (creator_profile_id, language_id)
);

alter table creator_profile_niches enable row level security;
alter table creator_profile_languages enable row level security;

-- Both lists follow their profile: the subquery on creator_profiles runs under its policies, so a
-- row is readable exactly when its profile is; only the profile's owner (or system) changes them.
create policy creator_profile_niches_select on creator_profile_niches for select
    using (exists (select 1 from creator_profiles p where p.id = creator_profile_id));
create policy creator_profile_niches_insert on creator_profile_niches for insert
    with check (app.is_system() or exists (select 1 from creator_profiles p
                                           where p.id = creator_profile_id and p.user_id = app.current_user_id()));
create policy creator_profile_niches_update on creator_profile_niches for update
    using (app.is_system() or exists (select 1 from creator_profiles p
                                      where p.id = creator_profile_id and p.user_id = app.current_user_id()))
    with check (app.is_system() or exists (select 1 from creator_profiles p
                                           where p.id = creator_profile_id and p.user_id = app.current_user_id()));
create policy creator_profile_niches_delete on creator_profile_niches for delete
    using (app.is_system() or exists (select 1 from creator_profiles p
                                      where p.id = creator_profile_id and p.user_id = app.current_user_id()));

create policy creator_profile_languages_select on creator_profile_languages for select
    using (exists (select 1 from creator_profiles p where p.id = creator_profile_id));
create policy creator_profile_languages_insert on creator_profile_languages for insert
    with check (app.is_system() or exists (select 1 from creator_profiles p
                                           where p.id = creator_profile_id and p.user_id = app.current_user_id()));
create policy creator_profile_languages_delete on creator_profile_languages for delete
    using (app.is_system() or exists (select 1 from creator_profiles p
                                      where p.id = creator_profile_id and p.user_id = app.current_user_id()));

grant select, insert, update, delete on creator_profiles, creator_profile_niches to ${app_role};
grant select, insert, delete on creator_profile_languages to ${app_role};
revoke update on creator_profile_languages from ${app_role};
grant execute on function app.is_visible_account(uuid), app.new_creator_handle(text) to ${app_role};

-- Creators who signed up before profiles existed.
do $$
declare
    creator record;
begin
    for creator in select id, display_name from users where role = 'CREATOR' order by created_at, id loop
        insert into creator_profiles (user_id, display_name, public_handle)
        values (creator.id, creator.display_name, app.new_creator_handle(creator.display_name));
    end loop;
end
$$;
