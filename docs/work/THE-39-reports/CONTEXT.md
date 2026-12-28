---
title: "THE-39 Reports from payments and deals"
description: "Brands see what they spent and on whom, creators what they earned and how promptly they were paid, and the admin how the pilot is going"
status: done   # briefed -> approved -> built -> in-review -> done
linear: https://linear.app/thecreatorspace/issue/THE-39
pr: https://github.com/Ri-dha/wasla/pull/74
---
# THE-39 Reports from payments and deals

Fourteenth backend slice behind the demo pages: the four report pages move to the API for everything that payments, deals, campaigns and accounts can answer. Numbers that need a connected platform account (views, engagement, cost per 1,000 views, follower growth) wait for platform stats and come with the plan's phase 15b.

## Requirements
- Reports were added by the approved designs, not the PRD; the Reports row of `../../_shared/plan/decisions.md` puts the payment-based reports before the pilot.
- FR-03 a user sees only their own: a brand's report holds only its campaigns and deals, a creator's only theirs, the platform report is for admins. FR-25 payment states are the source of every amount. See `../../_shared/product/srs.md` § Functional requirements.
- NFR-03: no new table is expected; reports read existing rows under the caller's RLS.

## Scope
- In, as tasks from `../../_shared/plan/tasks.md` phase 15a, in this order:
  1. RP-01 brand report: spend, payments confirmed, deals started and completed; spend by month; a row per campaign (creators, posts approved of total, spend) with a total; a row per creator (deals, paid, delivered on time, revisions used)
  2. RP-02 creator report: earned, still owed, overdue, deals, brands; earnings by month; delivered on time; average days to be paid and average days late; a row per brand with a total; the list of posts
  3. RP-06 admin report: signed contracts against the pilot gate, active brands, creators, payments tracked and the share paid late; new accounts by month; the funnel from published campaign to completed deal; sign-up reviews and the median hours to review; a row per niche with its disputes
  4. The parts of the campaign report that need no platform numbers (RP-10 in part): spend against agreed, the funnel from applications to approved posts, the posts with their links, payments per creator and how many were on time
  5. RP-04, RP-05 the brand, creator, campaign and admin report pages in API mode
- Filters: period (this month, last 6 months, this year, or a custom range of at most 24 months), campaign and platform for a brand, platform for a creator, city for the admin. Months are counted in Baghdad time.
- "Spend" and "earned" count confirmed payments only, whichever way they were confirmed. A payment closed by an admin in a dispute counts as neither paid nor owed.
- "On time" for a deliverable compares its first submission with its due date; for a payment, the day it was marked paid with its due date.
- A deleted account appears under the name kept on its deals.
- RP-03 charts and RP-07 exports exist already: each table downloads as CSV from the page and the page prints to PDF. The API returns numbers only.
- Out: views, likes, comments, engagement, cost per 1,000 views, views by day, follower growth, post performance against average, platform connection health (RP-08, RP-09, RP-11, RP-12 with THE-24 to THE-28); scheduled or emailed reports; a server-made PDF.

## Changes
- Data: no migration expected. If a report query proves slow, an index in a new migration.
- API, each answering only its own role (403 otherwise):
  - `GET /api/v1/me/reports/brand?period=&from=&to=&campaignId=&platform=`
  - `GET /api/v1/me/reports/campaigns/{id}`: the brand's own campaign, 404 otherwise
  - `GET /api/v1/me/reports/creator?period=&from=&to=&platform=`
  - `GET /api/v1/admin/reports?period=&from=&to=&cityId=`
- Web: `reports.*` in a new `web/src/lib/data/api/reports.ts`; the four pages run in API mode. The parts that need platform numbers are hidden while `hasCreatorStats` is off.

## Tests
- `BrandReportIT`, `CreatorReportIT` (FR-03, FR-25): each number against seeded deals across several months; the month boundary in Baghdad time; each filter; another brand's or creator's rows never counted; a closed payment and a cancelled deal handled as stated; the wrong role refused.
- `CampaignReportIT`: the funnel, the posts, the payments per creator; another brand's campaign answers 404.
- `AdminReportIT`: each number, the funnel, the review median, the niche rows, the city filter; a brand or creator gets 403.
- A timing test in the style of `CreatorSearchTimingIT`: each report under 1 second with a few thousand payments.
- Web: mocked-fetch tests per method; by hand in API mode: a deal taken to a confirmed payment appears in both sides' reports with the same amount, and the CSV of a table matches the screen.

## Open questions
None open. Answered by Ridha on 2026-12-28:
- A payment counts in the month it was confirmed, by the creator or by the 14-day rule. A month's total does not change afterwards.
- Until platform stats exist, the columns and sections that need them are hidden: views, engagement, cost per 1,000 views, views by day, follower growth, post performance against average and platform connections. The pages show them again through the existing `hasCreatorStats` switch when stats arrive; nothing reads "Not available".

## Built
Merged into `dev` in pull request 74 (RP-01, RP-02, RP-04 to RP-06, RP-10 in part). No migration and no new table; a new `iq.wasla.reports` package.

- A deal counts once its terms are signed, whatever its state now, so a deal cancelled through a dispute keeps its confirmed money. Money is counted by the confirmation time in Baghdad; deals, posts and accounts by the date of their own event in the period. Rows for campaigns, creators and brands list every signed deal that matches the filters, even with nothing in the period.
- As briefed, with these differences:
  - The first submission of a deliverable is not recorded, so "on time" compares the latest submission with the due date.
  - A creator's deals, brands and confirmed amounts are counted within the period, where the demo counts them for all time; agreed and still owed are as of today, so a row need not add up inside a period.
  - Sign-up reviews count decisions in the period; "waiting" is as of today.
  - In the campaign funnel "shortlisted" means on the shortlist now, so an applicant who was shortlisted and then accepted no longer counts there.
  - With the city filter an account counts when its profile is in the city, a campaign when its brand is, a deal when either side is.
  - Beyond hiding: a refused date range now shows its error above the last good report; the custom dates are limited to 24 months on the page; the CSV's "Posted" day is the Baghdad day.
- Hidden while `hasCreatorStats` is off, on screen, in the CSV and in print: every views, engagement and cost column and tile, the views charts, the follower cards, "against your usual", the connected-account funnel note and the platform connections table. "Verified creators" reads "Creators signed up".
- Checked end to end against the API in Compose on 2026-12-29: three deals (one completed, one with a payment only marked, one settled through a dispute with a payment closed) gave the same amounts in the brand, creator, campaign and admin reports; the closed payment counted as neither paid nor owed; the campaign and platform filters; another brand saw nothing and got 404 on the campaign report; every wrong role refused; each period and each refused custom range; a payment moved to 22:30 UTC on 30 November counted in December and one at 20:30 UTC in November; a deleted creator kept the name in the brand's report.
- Timing in CI's style of run, 3,000 payments on 1,500 deals: every report under 400 ms against a 1 second limit.
- Left open: an admin's reads pay for the party checks in the deals, campaigns and applications policies before the admin check, which a policy change would speed up; the pages were viewed by the build agent in English, Arabic (creator page) and at phone width (admin page), not in Kurdish and not printed; the new Arabic and Kurdish texts need a native review.
