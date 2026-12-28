---
title: "THE-39 Reports from payments and deals"
description: "Brands see what they spent and on whom, creators what they earned and how promptly they were paid, and the admin how the pilot is going"
status: approved   # briefed -> approved -> built -> in-review -> done
linear: https://linear.app/thecreatorspace/issue/THE-39
pr:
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
