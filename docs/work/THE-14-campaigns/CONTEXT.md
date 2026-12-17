---
title: "THE-14 Brands publish campaigns"
description: "A brand drafts a campaign, publishes it once its account is approved, edits it and closes it"
status: done   # briefed -> approved -> built -> in-review -> done
linear: https://linear.app/thecreatorspace/issue/THE-14
pr: https://github.com/Ri-dha/wasla/pull/39
---
# THE-14 Brands publish campaigns

Third backend slice behind the demo pages: the brand's side of campaigns. Two pages move from dummy data to the API: the brand's campaign list and the campaign editor. The campaign page's header and brief tab also become real; its applicant tabs wait for THE-16.

## Requirements
- PRD C1, C2. See `../../_shared/product/prd.md` § Functional requirements by feature.
- FR-08 create with the C1 fields, save as draft or publish; FR-09 state moves only draft → open → closed → completed, and an admin can close any campaign; FR-02 the gate before publishing; FR-03 a brand never reads another brand's drafts. See `../../_shared/product/srs.md` § Functional requirements and § Data requirements (access rules for `campaigns`).
- NFR-03 RLS on every table.

## Scope
- In, as tasks from `../../_shared/plan/tasks.md` phase 5, in this order:
  1. C-01 `campaigns` table
  2. C-02 the state machine, with an audit row for every move
  3. C-03 create, edit, delete a draft
  4. C-04 publish, behind the review gate built in THE-37 (`AccountGate`)
  5. C-05 the brand's list with counts per state, and one campaign for its owner or an admin
  6. C-08 a daily job that closes campaigns after their application deadline
  7. C-06, C-07 the campaign list and editor pages on the API
- Close early by the owner; close by an admin (API only: the admin screen is THE-23).
- Out: creators browsing and applying (THE-15); applicants, shortlist, accept, reject and invite (THE-16, THE-17), so applicant and deal counts are zero for now; C-09 completing a campaign when its deals finish (with THE-18); translated versions of a campaign's text (one language, as typed).

## Changes
- Data: `V010` `campaigns` (brand profile, title, summary, brief, requirements, budget min and max in whole IQD as bigint, target country, follower minimum, application deadline, content due date, state, published at, closed at) with `campaign_platforms`, `campaign_deliverable_types` and `campaign_niches`. RLS per the SRS: the owning brand reads and writes its own in any state; other signed-in users read a campaign only when it is open and its brand's account is active and approved; admins all. A draft may have empty fields; publishing requires every C1 field. `V011` the lock table for scheduled jobs (ShedLock), also under RLS.
- API:
  - `GET /api/v1/me/campaigns?state=` → rows with counts, plus counts per state.
  - `POST /api/v1/me/campaigns` (a draft), `PUT /api/v1/me/campaigns/{id}` (an open campaign refuses a change to a locked field with 409 `invalid_state` naming the field), `DELETE /api/v1/me/campaigns/{id}` (drafts only).
  - `POST /api/v1/me/campaigns/{id}/publish` → 403 `email_unverified`, `review_pending` or `review_rejected` from the gate; 400 `validation_failed` naming each missing field.
  - `POST /api/v1/me/campaigns/{id}/close`; `POST /api/v1/admin/campaigns/{id}/close`.
  - `GET /api/v1/campaigns/{id}` for the owner and admins in this slice (creators in THE-15).
  - Rules: budget min ≤ max, both positive whole dinars; application deadline today or later when publishing; content due date on or after the application deadline; 1 to 3 niches; at least one platform and one deliverable type that the chosen platforms offer.
  - The job runs once a day, takes a lock so two API instances cannot both run it, and writes an audit row per campaign it closes.
- Web: `web/src/lib/data/api/campaigns.ts` added to `apiSource` (`listMine`, `get`, `create`, `update`, `publish`, `close`, `deleteDraft`); the list, editor and campaign header run in API mode with no redesign.

## Tests
- RLS: another brand cannot read a draft or change any campaign; a creator reads an open campaign and not a draft; an open campaign of a suspended brand is hidden; admins read all.
- `CampaignStateTest`: every allowed and every refused move. `CampaignIT`: create, edit, delete a draft, publish (each gate outcome, each missing field), close, admin close, non-owner refused, audit rows written.
- `CampaignCloseJobIT` with a fixed clock: still open at 23:59 Baghdad time on the deadline day, closed after midnight; runs once under the lock.
- Web: mocked-fetch tests per method; by hand in API mode: draft, publish blocked while in review, approve as admin, publish, edit, close.

## Open questions
None open. Answered by Ridha on 2026-12-17:
- Once a campaign is open the brand may change only its text (title, summary, brief, requirements) and move its two dates later. Budget, platforms, deliverable types, niches, target country and follower minimum are locked. A closed campaign cannot be edited.
- Creators can apply through the end of the deadline day, Baghdad time; the job closes the campaign after midnight.
- A filled-in brand profile is not required to publish; a verified email and an approved account are.

## Built
Merged into `dev` in pull request 39 (C-01 to C-08).

- As briefed, with these additions: the database itself refuses any state move other than draft → open → closed → completed; a deliverable type must be one its platforms offer, even in a draft; the server fills the summary from the brief's first sentence when none is sent; the demo follows the same open-campaign editing rule.
- ShedLock 7.11.0 for scheduled jobs; `wasla.jobs.enabled` switches them off (it is off in tests).
- Checked end to end against the API in Compose on 2026-12-17: draft, ownership, each gate outcome on publish, the open-campaign editing rules, close, admin close, and the audit rows.
- Left open: creators browsing and applying (THE-15); applicants and counts (THE-16); completing a campaign when its deals finish (THE-18); the admin close button (THE-23); the daily job was verified with a fixed clock, not seen firing in a running stack.
