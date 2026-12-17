-- V011: the lock table for scheduled jobs (ShedLock; THE-14 C-08, NFR-03). One row per job name,
-- so two API instances never run the same job at once.

create table shedlock (
    name       varchar(64)  primary key,
    lock_until timestamptz  not null,
    locked_at  timestamptz  not null,
    locked_by  varchar(255) not null
);

alter table shedlock enable row level security;

-- ShedLock runs its own JDBC statements outside RlsJpaTransactionManager, so wasla.user_id and
-- wasla.system are never set there. The rows hold job names and times only: the API's role may
-- use them all, and nobody deletes one.
create policy shedlock_api on shedlock to ${app_role}
    using (true) with check (true);

grant select, insert, update on shedlock to ${app_role};
revoke delete on shedlock from ${app_role};
