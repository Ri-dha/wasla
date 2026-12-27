---
title: "THE-23 Admin and disputes"
description: "Either side of a deal can raise a dispute, and the admin sees the whole platform, reads any deal and settles disputes"
status: approved   # briefed -> approved -> built -> in-review -> done
linear: https://linear.app/thecreatorspace/issue/THE-23
pr:
---
# THE-23 Admin and disputes

Thirteenth backend slice behind the demo pages: the admin overview and the admin deals page move to the API, and disputes start to work for the two sides. The deal state `disputed` and its columns have existed since THE-18; nothing could reach them until now.

## Requirements
- PRD D7 either side can raise a dispute; AD2 the admin views any deal and its dispute flag. See `../../_shared/product/prd.md` § Functional requirements by feature.
- FR-24 raising a dispute sets the deal to disputed and notifies the admin; FR-09 an admin can close any campaign; FR-03 only admins reach admin pages and calls. See `../../_shared/product/srs.md` § Functional requirements.
- NFR-03 RLS on every table.

## Scope
- In, as tasks from `../../_shared/plan/tasks.md` phase 13 (and the dispute half of D-07), in this order:
  1. D-07 raise a dispute: either side, with a reason of 20 to 1,000 characters, on a deal that is active or in review
  2. AD-04 settle a dispute: the admin picks an outcome (back to work, completed, cancelled) and writes a note both sides read
  3. AD-03 admin deals list (disputed first, filters by state and text) and deal detail: the same record the two sides see, read-only
  4. AD-01 overview numbers: users by role, campaigns open and in draft, signed contracts against the pilot gate, deals by state, open disputes and the oldest one's age, disputes waiting, accounts to review
  5. AD-02 overview page and AD-05 deals and disputes page in API mode
  6. AD-06 an admin closes any open campaign, with a required note the brand reads
  7. AD-07 the history of one deal, campaign or user: who, from, to, when
- While a deal is disputed nothing on it moves: no terms, deliverable or payment action (messages stay open), and the clock that confirms a marked payment by itself stops and restarts at settlement.
- A deal can be disputed again after it went back to work; each dispute keeps its own reason, outcome and note.
- Notices and emails: the other side and every admin when a dispute is raised; both sides when it is settled; the brand when an admin closes its campaign. A line in the deal's thread for each.
- "Back to work" returns the deal to the state it had before the dispute. "Completed" and "cancelled" are final, and complete the campaign if it was waiting on this deal.
- Out: the admin editing terms, deliverables or payments; moving money or refunds (the platform holds none); an admin page listing all campaigns (the close action sits on the campaign page an admin already opens); admin reports (THE-39); grouping the admins' sign-up emails.

## Changes
- Data: one migration, the next free number. A `deal_disputes` table (deal, raised by, reason, state before, raised at, outcome, note, settled by, settled at) with RLS in the same migration: the two sides and admins read; only system code writes. The dispute columns on `deals` stay as the current one's summary. A closing note on `campaigns`, and a closed-by-admin mark on `payments`.
- API:
  - `POST /api/v1/deals/{id}/dispute` with the reason; refused with `invalid_state` outside active and in review.
  - `POST /api/v1/deals/{id}/dispute/withdraw`, for the side that raised it.
  - `POST /api/v1/admin/deals/{id}/settle` with outcome and note.
  - `GET /api/v1/admin/overview`; `GET /api/v1/admin/deals?state=&disputesOnly=&text=`; `GET /api/v1/admin/deals/{id}`.
  - `POST /api/v1/admin/campaigns/{id}/close` with the note.
  - `GET /api/v1/admin/audit?entityType=&entityId=`.
  - Everything under `/admin` answers 403 to anyone who is not an admin. Each action writes an audit row.
- Web: `deals.raiseDispute`, `admin.overview`, `listDeals`, `getDeal`, `settleDispute` in the data layer's API source, and the `hasDisputes` switch turned on; the overview and deals pages run in API mode with no redesign. Two small additions: a History panel in the admin's deal and user panels, and a Close campaign button with its note on the campaign page when an admin is looking.

## Tests
- RLS: a third party reads no dispute; neither side writes one or changes its outcome.
- `DisputeIT` (FR-24): who may raise and in which states; the reason's limits; the deal is disputed and remembers its state; every action on a disputed deal is refused; the marked-payment clock stops and restarts; a second dispute after going back to work.
- `SettleDisputeIT`: each outcome and the state it leaves; the note required; only an admin; a deal not disputed refused; the campaign completes when it was waiting; audit rows; notices to both sides.
- `AdminOverviewIT`, `AdminDealsIT` (FR-03): each number against seeded data; the filters and the order; a brand or creator gets 403 on every admin call.
- `AdminCampaignCloseIT` (FR-09): open closes, other states refused, the brand is told with the note.
- `AuditViewIT`: the rows of one entity in order, with the actor's name.
- Web: mocked-fetch tests per method; by hand in API mode: a creator raises a dispute, the brand sees the deal frozen, the admin finds it at the top of the list, reads the thread, settles it, and both sides see the outcome and the note.

## Open questions
None open. Answered by Ridha on 2026-12-27:
- The thread stays open while a deal is disputed: both sides write and attach files, and the admin reads it. This replaces the THE-21 rule for disputed deals. The thread still closes when the deal is completed or cancelled. The admin does not write in the thread; their word is the settlement note.
- The side that raised a dispute can take it back. The deal returns to the state it had before, and the other side and the admins are told. The other side cannot take it back.
- When a dispute is settled as completed or cancelled, each payment not yet confirmed is closed as it stands: it keeps its state, shows as closed by the admin, takes no further action and sends no reminder or overdue notice. Totals of money owed leave it out.
- A dispute is possible only while the deal is active or in review. A completed deal stays final.

## Built
