---
title: "THE-19 Deliverables: submit, approve, request changes"
description: "The creator submits each piece of content with its post link; the brand approves it or asks for changes within the agreed revisions"
status: approved   # briefed -> approved -> built -> in-review -> done
linear: https://linear.app/thecreatorspace/issue/THE-19
pr:
---
# THE-19 Deliverables: submit, approve, request changes

Eighth backend slice behind the demo pages: the deliverables column of a deal's Work tab moves from read-only to the API. THE-18 already creates the `deliverables` rows when the terms lock; this slice adds the moves on them.

## Requirements
- PRD D3 and D4. See `../../_shared/product/prd.md` § Functional requirements by feature.
- FR-20 a creator submits a deliverable with a post URL and an optional screenshot, and the deal moves to *in review*; FR-21 a brand approves or requests changes with a note, and change requests beyond the agreed revision count are blocked; FR-03 only the deal's parties and admins read them. See `../../_shared/product/srs.md` § Functional requirements.
- NFR-03 RLS on every table; NFR-05 rate limits on uploads.

## Scope
- In, as tasks from `../../_shared/plan/tasks.md` phase 9, in this order:
  1. DL-02 the creator submits a deliverable: a post link and an optional screenshot; the deal becomes in review
  2. DL-03 the brand approves, or requests changes with a note; each request uses one of the deal's agreed revisions, and a request with none left is refused
  3. The deal's state follows its deliverables: in review while any is waiting for the brand, active otherwise
  4. DL-05 the deliverables column of the Work tab on the API: progress steps, the brand's review card, the creator's submit form
- Three fixes left open by THE-18, on the same pages:
  - deal pages compare dates in Baghdad time, not the browser's
  - the terms editor offers only the content types the chosen platform has
  - "Submit content" on the Deals list opens the submit form
- A screenshot is a JPG or PNG up to 10 MB, readable only by the deal's two parties and admins.
- Out: marking and confirming payments, and completing the deal once everything is approved and paid (THE-20, which finishes FR-22); messages (THE-21); notices (THE-22); disputes (THE-23); reading the post's numbers from the platform (THE-24 to THE-28, THE-39).

## Changes
- Data: one migration, the next free number. Opens the moves on `deliverables` in a database guard: its creator moves `TODO`, `CHANGES_REQUESTED` or `SUBMITTED` to `SUBMITTED`; its brand moves `SUBMITTED` to `APPROVED` or `CHANGES_REQUESTED`. Adds `deals.revisions_used`, and the deal moves active ↔ in review. A new file purpose for deliverable screenshots. No new table.
- API:
  - `POST /api/v1/deliverables/{id}/submit` `{ postUrl, screenshotFileId? }` → the deliverable; 409 `invalid_state` unless the deal is active or in review and the deliverable is not yet approved.
  - `POST /api/v1/deliverables/{id}/approve`.
  - `POST /api/v1/deliverables/{id}/request-changes` `{ note }` → 409 `revisions_exhausted` when the agreed revisions are used up; the note is required, up to 1,000 characters.
  - 404 `deliverable_not_found` to anyone who is not the right party; admins read and never act.
  - `GET /api/v1/deals/{id}` returns real `revisionsUsed` and `revisionsLeft`, what the viewer may do on each deliverable, and the screenshot.
  - Each move writes an audit row.
- Web: `deliverables.submit`, `approve`, `requestChanges` in a new `web/src/lib/data/api/deliverables.ts`; the deliverables column runs in API mode with no redesign; the payments column stays read-only.

## Tests
- RLS: another creator cannot submit; the creator cannot approve their own; the brand cannot submit; nobody outside the deal reads a deliverable or its screenshot; a party cannot make a move the guard does not allow.
- `DeliverableSubmitIT`: link rules, with and without a screenshot, another user's file refused, the deal becoming in review, submitting again after changes were requested, refused on a deal that is negotiating or cancelled.
- `DeliverableReviewIT`: approve; request changes needs a note; the revision count; `revisions_exhausted`; the deal returning to active; audit rows.
- Web: mocked-fetch tests per method; a unit test for the Baghdad date; by hand in API mode: the creator submits with a screenshot, the brand requests changes, the creator submits again, the brand approves, and both sides see each state.

## Open questions
None open. Answered by Ridha on 2026-12-23:
- A post link is https and on the deliverable's platform: instagram.com for Instagram, tiktok.com for TikTok, youtube.com or youtu.be for YouTube, with or without `www.` or `m.`. Anything else is refused with `validation_failed` on `postUrl`.
- While a submission waits for the brand, its creator may submit again to replace the link or screenshot. It uses no revision and the brand reviews the latest.
- An approval is final: an approved deliverable never changes state again.
- A creator may submit after the due date. Both sides see the deliverable marked late with the number of days, worked out in Baghdad time and never stored.

## Built
