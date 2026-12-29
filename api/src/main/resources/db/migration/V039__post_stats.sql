-- V039: the numbers of each approved post (THE-39 RP-08, IF-03, FR-03, NFR-03).
--
-- One row per deliverable per day in Asia/Baghdad while the post is being read; a second read on
-- the same day replaces the first. A post's current numbers are those of its latest row. A post
-- that could never be read has a single row with the reason instead; it goes when a read succeeds.
-- Only the normalised numbers are stored, never a platform's raw answer.
--
-- Keyed to the deliverable and to nothing of the creator's platform account: the numbers stay
-- when the account is disconnected or the creator's Wasla account is deleted.

create table post_stats (
    id             uuid primary key default gen_random_uuid(),
    deliverable_id uuid        not null references deliverables (id) on delete cascade,
    day            date        not null,
    views          bigint      check (views >= 0),
    likes          bigint      check (likes >= 0),
    comments       bigint      check (comments >= 0),
    -- When the platform says the post went up.
    posted_at      timestamptz,
    unavailable    text        check (unavailable in ('NO_ACCOUNT', 'DISCONNECTED', 'NOT_FOUND')),
    read_at        timestamptz not null,
    created_at     timestamptz not null default now(),
    updated_at     timestamptz not null default now(),
    constraint post_stats_deliverable_day_key unique (deliverable_id, day),
    constraint post_stats_numbers_or_reason check (
        (unavailable is null and views is not null and likes is not null and comments is not null
            and posted_at is not null)
        or (unavailable is not null and views is null and likes is null and comments is null
            and posted_at is null))
);

alter table post_stats enable row level security;

-- The subquery on deliverables runs under its policies: whoever reads the deliverable (the deal's
-- two sides and admins) reads its numbers.
create policy post_stats_select on post_stats for select
    using (exists (select 1 from deliverables x where x.id = deliverable_id));
create policy post_stats_insert on post_stats for insert
    with check (app.is_system());
create policy post_stats_update on post_stats for update
    using (app.is_system())
    with check (app.is_system());
create policy post_stats_delete on post_stats for delete
    using (app.is_system());
