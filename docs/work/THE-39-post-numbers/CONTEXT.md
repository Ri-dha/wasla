---
title: "THE-39 Numbers per post in reports"
description: "Brands see the views and engagement each sponsored post got and what 1,000 views cost them; creators see how their sponsored posts did"
status: done   # briefed -> approved -> built -> in-review -> done
linear: https://linear.app/thecreatorspace/issue/THE-39
pr: https://github.com/Ri-dha/wasla/pull/80
---
# THE-39 Numbers per post in reports

Sixteenth backend slice, and the second half of the reports (the plan's phase 15b): Wasla reads the views, likes and comments of each approved post from the creator's connected account, and the report columns hidden since `../THE-39-reports/CONTEXT.md` are filled. Built against the fake adapter, as platform stats were; each real adapter later adds one read.

## Requirements
- The approved report designs (`BrandReports`, `CampaignReport`, `CreatorReports`); the Reports row of `../../_shared/plan/decisions.md` puts per-post numbers after platform stats.
- IF-01 one adapter shape; IF-02 retry with backoff, three times at most; IF-03 only normalised numbers are stored. FR-03 a post's numbers are read only by the two sides of its deal and admins. NFR-03 RLS on the new table. See `../../_shared/product/srs.md`.
- The rules of `../../_shared/conventions/stats.md` apply unchanged.

## Scope
- In, as tasks from `../../_shared/plan/tasks.md` phase 15b, in this order:
  1. RP-08 a `post_stats` table and a read of one post through the adapter: views, likes, comments, and the day it was posted
  2. The reading schedule: once when the brand approves the deliverable, then daily with the stats sync for 30 days after the post went up
  3. RP-09 views, engagement and cost per 1,000 views in the brand report: tiles, the views by campaign chart, and the columns per campaign and per creator
  4. RP-10 the rest of the campaign report: views, likes and comments, cost per 1,000 views against the brand's average, views on day 1 to 7 after posting, a row of numbers per post, and when the numbers were last read
  5. RP-11 the rest of the creator report: views and engagement per sponsored post and how each did against the creator's usual views on that platform
- A post is read from the creator's connected account on the deliverable's platform. When there is no such account, the account is disconnected, or the platform does not find the post under that account, a post never read shows "Not available", counts in no total, and its row says which of the three it is; a post read before keeps its last numbers.
- Engagement of a post is likes plus comments over views. Cost per 1,000 views is confirmed spend over views, shown only where there are views. A campaign's or creator's figures are sums over their posts that have numbers.
- A post's numbers are those of its latest read; the first seven days are also kept one per day for the views-by-day chart.
- Shown whenever the post's platform can be connected; with no adapter switched on the report pages look as they do today. This replaces the `hasPostStats` build switch.
- The fake adapter invents steady, repeatable numbers for a post address, growing over its first days, and does not find addresses that contain `missing`.
- The export of my data gains the creator's post numbers.
- Out: the real platform adapters (THE-26 to THE-28); numbers on the deal page itself; reach, saves, shares and audience per post; alerts when a post underperforms; charging or adjusting payment by performance.

## Changes
- Data: one migration, the next free number. `post_stats` (deliverable, day, views, likes, comments, posted at, read at, the reason when not available) with RLS in the same migration: whoever reads the deliverable reads its numbers; only system code writes.
- API: no new endpoint. `PlatformAdapter` gains the read of one post. The four report answers gain the fields above. The stats sync job also reads posts that are due.
- Web: the report pages show the per-post parts by the run-time list of platforms; `reports.*` maps the new fields.

## Tests
- RLS: a third party reads no post numbers; neither side writes them.
- `PostStatsIT` (IF-02): a read on approval; daily reads until the window ends and none after; a post not found, no account and a disconnected account each recorded with its reason; a temporary failure retried and left for tomorrow without losing the last numbers.
- `BrandReportIT`, `CampaignReportIT`, `CreatorReportIT`: each new number against seeded post numbers; posts without numbers left out of sums; cost per 1,000 views absent with no views; views by day; against the creator's usual; another brand or creator sees nothing (FR-03).
- The report timing test still under 1 second with post numbers on every deliverable.
- Web: mocked-fetch tests for the mapping; by hand in API mode with the fake adapter: approve a post and see its numbers in the campaign report, the brand report and the creator's report, and a post with a `missing` address shown as not available.

## Open questions
None open. Answered by Ridha on 2026-12-29:
- A post is read daily for 30 days after it went up, then its last numbers stand as final. A post approved more than 30 days after it went up is read once.
- When the creator disconnects the account or deletes their Wasla account, the numbers already read stay in both sides' reports with the day they were read, and nothing more is read. The account's own stats (followers, audience) are still deleted. A reconnected account resumes reading posts still inside their 30 days.

## Built
Merged into `dev` in pull request 80 (RP-08 to RP-11). The rules are now in `../../_shared/conventions/stats.md`.

- Migration: `V039` `post_stats` with its RLS. `PlatformAdapter` gains `fetchPost`. One new setting, `WASLA_POST_STATS_DAYS` (30).
- As briefed, with these differences:
  - In the brand report a post's numbers count when its approval falls in the period, while spend counts by confirmation, so cost per 1,000 views can divide one month's spend by another month's views.
  - Money paid on a deal whose post has no numbers is still in the spend, so it raises the cost per 1,000 views.
  - Views are empty, not 0, where no post has numbers; those tiles and cells read "None".
  - Engagement of a row is weighted by views, not an average of each post's rate.
  - Views by day shows views gained on each of the first seven days, and a day needs that day's read and the one before.
  - Cost per 1,000 views is in whole dinars. A creator row's cost is in the answer but has no column, as the design has none.
  - The not-available reason is also on the creator's own post rows. A submitted post not yet approved shows "Not available" with no reason.
  - The fake adapter also reads `days-N` in a post address as "posted N days before submission".
  - A temporary failure reading posts skips that account's other posts for the day.
- Checked end to end against the API in Compose on 2026-12-29, the job run every minute:
  - No numbers before approval; each approval answered in about 20 ms and the numbers were there within seconds.
  - A post with a connected account read; one with no account and one the platform did not find each recorded with its reason and counted in no total.
  - The same views, engagement and cost per 1,000 views in the campaign report, the brand report and the creator's report; the creator's post measured against their usual views.
  - Another brand reads no row and no report; a party reads its own deal's numbers and changes none.
  - Two more job runs left one row per post for the day.
  - A creator who connected afterwards had their post read at the next run.
  - After the creator disconnected and then deleted their account, the post's numbers stayed in the brand's report under the kept name.
  - The export lists the creator's post numbers.
- Left open: views by day beyond day 1 needs real days and rests on the tests; with no adapter on, the API still answers with numbers already read and only the pages hide them; `ReminderJobIT.oneHeldAndTurnedOff` failed once in a busy run on the build machine, in code this slice did not touch, and looks like an ordering race when two application notices are emailed in one batch; pages were viewed by the build agent in English and Arabic, not Kurdish, print or CSV; the new Arabic and Kurdish texts need a native review.
