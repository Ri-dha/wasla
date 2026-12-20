---
title: "THE-15 Creators browse campaigns and apply"
description: "A creator finds open campaigns, applies once with a pitch and a price, and follows their applications"
status: done   # briefed -> approved -> built -> in-review -> done
linear: https://linear.app/thecreatorspace/issue/THE-15
pr: https://github.com/Ri-dha/wasla/pull/42
---
# THE-15 Creators browse campaigns and apply

Fourth backend slice behind the demo pages: the creator's side of campaigns. Three pages move from dummy data to the API: browse campaigns, campaign detail with the apply form, and my applications. What a brand does with an application is THE-16.

## Requirements
- PRD C3, C4. See `../../_shared/product/prd.md` § Functional requirements by feature.
- FR-10 filter open campaigns by platform, niche, budget and country; FR-11 apply once per campaign with a pitch up to 1,000 characters and a price in IQD, unverified creators may apply; FR-12 no applications after the deadline or when the campaign is not open; FR-02 the gate before applying. See `../../_shared/product/srs.md` § Functional requirements and § Data requirements (access rules and states for `applications`).
- NFR-03 RLS on every table; NFR-05 the apply endpoint is rate limited.
- Decision of 2026-12-10: creators without a connected account can apply, shown as Unverified.

## Scope
- In, as tasks from `../../_shared/plan/tasks.md` phase 6, in this order:
  1. AP-01 `applications` table
  2. AP-02 browse open campaigns: filters, sort, paging
  3. AP-03 one campaign as a creator sees it: the brand, whether they may apply and why not, their own application, a suggested price from their rate card
  4. AP-04 apply
  5. AP-05 withdraw
  6. AP-06 to AP-08 the three pages on the API
- Out: the brand's applicant list, shortlist, accept and reject (THE-16); invitations, so the invitation section stays empty (THE-17); deals, so an accepted application has no deal link yet (THE-18); notices to the brand (THE-22); connected-platform stats on the application (THE-24 to THE-28: every creator counts as Unverified until then).

## Changes
- Data: `V012` `applications` (campaign, creator profile, state, origin, pitch, proposed price in whole IQD as bigint, decided at, seen by brand; one row per campaign and creator). RLS per the SRS: the creator reads and creates their own; the brand that owns the campaign reads its applications; admins all; state changes go through the API's rules. The `campaigns` read rule gains one case: a creator keeps seeing a campaign they applied to after it closes, so their applications page still works.
- API:
  - `GET /api/v1/campaigns?text=&platform=&niche=&budget=&country=&sort=&page=` for creators: open campaigns of visible brands whose deadline has not passed, with the creator's own application state and eligibility on each. Sort: closing soon, newest, highest budget.
  - `GET /api/v1/campaigns/{id}` now also answers a creator, with `myApplication`, `eligible`, `closesInDays` and `applyAs` (suggested price from the creator's rate card; `blockedBy` naming the reason applying is refused).
  - `POST /api/v1/campaigns/{id}/applications` `{ pitch, proposedPrice }`: the gate (`email_unverified`, `review_pending`, `review_rejected`), then `invalid_state` when not open, `deadline_passed`, `already_applied` (a withdrawn application may be replaced by a new one); `eligible` is always true until follower counts exist; rate limited per creator.
  - `POST /api/v1/me/applications/{id}/withdraw`; `GET /api/v1/me/applications` with counts per tab.
  - Each application state change writes an audit row.
- Web: `campaigns.browse` and the creator's `campaigns.get` in `web/src/lib/data/api/campaigns.ts`; a new `web/src/lib/data/api/applications.ts` with `apply`, `withdraw`, `listMine`; the three pages run in API mode with no redesign.

## Tests
- RLS: a creator cannot read another creator's application; a brand reads applications on its own campaigns and not on others'; a creator cannot change an application's state directly.
- `CampaignBrowseIT`: each filter, each sort, paging; drafts, closed campaigns, campaigns past their deadline and campaigns of suspended brands never appear.
- `ApplicationIT`: each gate outcome, not open, deadline passed (end of the deadline day in Baghdad time), a second application refused, pitch over 1,000 characters, a price that is not whole positive dinars, the rate limit, withdraw, audit rows.
- Web: mocked-fetch tests per method; by hand in API mode as a creator: browse with filters, open a campaign, see why applying is blocked while in review, apply after approval, see it under My applications, withdraw.

## Open questions
None open. Answered by Ridha on 2026-12-17:
- Until follower counts exist, a campaign's follower minimum is shown but not enforced: anyone who passes the gate may apply, and shows as Unverified. Enforcement arrives with platform stats (THE-24 to THE-28).
- No editing in place. A creator may withdraw and apply again while the campaign is open; the new application replaces the withdrawn one, so there is still one row per campaign and creator.
- Any whole positive price is accepted; the form shows a note when it is outside the campaign's budget range.

## Built
Merged into `dev` in pull request 42 (AP-01 to AP-08).

- As briefed, with these additions: an `applied_at` column records when the current application was sent, so ordering stays right after applying again; the database enforces the allowed state moves per actor; a brand or admin calling the browse endpoint gets 403; the demo was changed to follow the same decisions (it used to enforce the follower minimum and block applying again).
- The endpoint code for AP-02 to AP-05 sits in one commit, saved when the build was interrupted; the commits after it add the tests.
- Checked end to end against the API in Compose on 2026-12-20: browse and its filters, the gate, the suggested price, validation, a price above the budget on a campaign with a follower minimum, one application per campaign, withdraw and apply again in the same row, and a creator still seeing a closed campaign they applied to.
- Left open: brands reviewing applicants (THE-16); invitations (THE-17); deals (THE-18); follower minimum enforcement (THE-24 to THE-28); the success notice says the brand has been notified, which is not true until THE-22; admins can read but not change applications.
