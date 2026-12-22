---
title: "THE-18 Deals and contract terms"
description: "An accepted application or invitation becomes a deal; both sides edit and accept the terms until they lock and the deal starts"
status: done   # briefed -> approved -> built -> in-review -> done
linear: https://linear.app/thecreatorspace/issue/THE-18
pr: https://github.com/Ri-dha/wasla/pull/52
---
# THE-18 Deals and contract terms

Seventh backend slice behind the demo pages: the Deals list and the Terms page move from dummy data to the API. Builds on THE-16 and THE-17, where accepting only recorded the decision.

## Requirements
- PRD D1, D2 and D7. See `../../_shared/product/prd.md` § Functional requirements by feature.
- FR-17 accepting an application or invitation creates a deal in *negotiating* with draft terms; FR-18 either side edits the draft and an edit clears the other side's acceptance; FR-19 when both accept, the terms lock as a numbered version and the deal becomes *active*; FR-24 either side raises a dispute; FR-03 only the two parties and admins read a deal. See `../../_shared/product/srs.md` § Functional requirements and § Data requirements.
- NFR-03 RLS on every table.

## Scope
- In, as tasks from `../../_shared/plan/tasks.md` phase 8, in this order:
  1. D-01 `deals` table with RLS: the brand and the creator of the deal read it, admins read all, nobody else
  2. D-02 `contract_terms` table with RLS: one row per version; a locked row can never change
  3. D-03 a deal with version 1 of the terms is created when an application or invitation is accepted, and once for every application already accepted before this slice
  4. D-04 the deal's states and allowed moves, each with an audit row
  5. D-05 edit the draft: saves a new version, accepted by the editor, the other side's acceptance cleared
  6. D-06 accept: when both have accepted the newest version it locks and the deal becomes active
  7. D-07 cancel while negotiating
  8. D-08 the deals list with tab counts and each deal's next step
  9. D-09 to D-12 the Deals list, the deal header and tabs, the Terms page with changed-field highlights and who has accepted, and the version history
- Version 1 of the terms: one deliverable per deliverable type on the campaign, due on the campaign's content date; the price the creator proposed (or the price set when accepting an invitation); 1 revision; usage rights "organic repost for 3 months".
- Terms rules: at least one deliverable; price in whole dinars; revisions 0 to 5; the payments add up to the price; no date in the past. The price may differ from the campaign's budget.
- The accepted application and the campaign page link to the deal, replacing the note added in THE-16.
- Out: raising a dispute (with THE-23); submitting and approving deliverables (THE-19); marking and confirming payments (THE-20); the message thread (THE-21); notices (THE-22); an admin settling a dispute (THE-23). The Work and Messages tabs of a deal keep showing "not available yet" in API mode.

## Changes
- Data: four migrations (deals, contract terms, deliverables, payments), the next free numbers after THE-17's. `deals` (campaign, brand profile, creator profile, application, state, current and locked version, started, completed and cancelled times, the dispute's reason, who raised it, when, and the state before it) and `contract_terms` (deal, version, deliverables and payments as JSON, price, revisions, usage rights, editor, the two accepted-at times, locked-at). RLS in each table's own migration; a trigger refuses any change to a locked version; a guard enforces the allowed state moves per actor.
- API:
  - `GET /api/v1/me/deals?tab=` → rows with the other party, campaign, state, price, next step, plus tab counts; an admin gets every deal.
  - `GET /api/v1/deals/{id}` → the deal, current terms, what the viewer may do; 404 to anyone who is not a party or an admin.
  - `GET /api/v1/deals/{id}/terms` → every version, newest first, each with what changed from the one before.
  - `POST /api/v1/deals/{id}/terms` → a new draft version; 409 `invalid_state` unless negotiating.
  - `POST /api/v1/deals/{id}/terms/{version}/accept` → 409 `stale_version` if it is not the newest.
  - `POST /api/v1/deals/{id}/cancel`.
  - Accepting an application or invitation now returns the new `dealId`.
- Web: a new `web/src/lib/data/api/deals.ts` for `list`, `get`, `listTermsVersions`, `editTerms`, `acceptTerms`, `cancel`; the Deals list and Terms pages run in API mode with no redesign.

## Tests
- RLS: a third brand and a third creator read neither the deal nor its terms; a party cannot change a locked version; a party cannot make a state move the guard does not allow.
- `DealCreationIT`: a deal per accepted application and per accepted invitation, version 1 as specified, one deal per application, the backfill of earlier acceptances.
- `DealStateMachineTest`: every allowed and refused move.
- `TermsNegotiationIT`: an edit makes a new version and clears the other side's acceptance; accepting an old version is refused; both accepting locks the version and starts the deal; each validation rule; no edit after the lock.
- `DealCancelIT`: cancel only while negotiating, by either side; refused once active.
- `DealLockIT`: locking creates one deliverable per terms deliverable and one payment per terms payment, readable by both parties and nobody else.
- `DealListIT`: tabs, counts, next step, the admin's view.
- Web: mocked-fetch tests per method; by hand in API mode: a brand accepts an applicant, both sides open the deal, one edits the price, the other accepts, the first accepts, and the deal shows as active with the locked version in the history.

## Open questions
None open. Answered by Ridha on 2026-12-22:
- The first draft's payments: half when work starts, due a week after the deal is created, and half a week after the campaign's content date, due after the last approval. An odd dinar goes to the second payment.
- This slice adds the `deliverables` and `payments` tables, each with RLS in its own migration, and fills them when the terms lock. Both sides read them on the deal; submitting, approving, marking paid and confirming come with THE-19 and THE-20.
- Raising a dispute waits for THE-23. The columns and the state exist, the endpoint is not built, and the button is hidden in API mode. D-07 is cancel only.
- An active deal cannot be cancelled by either side; ending it goes through a dispute.

## Built
Merged into `dev` in pull request 52 (D-01 to D-12, plus the deliverables and payments tables).

- Migrations: `V017` deals, `V018` contract terms, `V019` deliverables, `V020` payments. Deliverable and payment rows are written by triggers when a deal moves from negotiating to active.
- As briefed, with these differences: the backfill of earlier acceptances is a start-up step (`DealBackfill`), not a migration; the state machine and the database guard allow only this slice's moves (negotiating to active or cancelled), and later slices add theirs; there is no `revisions_used` column yet (the API answers 0); a suspended counterpart is still shown by name on a deal; an admin reads deals through the API but the admin deal pages wait for THE-23.
- In API mode three data-layer flags (`hasDisputes`, `hasDealWork`, `hasMessages`) hide the dispute button, make the Work tab read-only and leave Messages as "not available yet".
- Checked end to end against the API in Compose on 2026-12-22: a deal per accepted application and per accepted invitation; who reads a deal; version 1's contents with an odd price; each refused edit; an edit clearing the other side's acceptance; a stale version refused; the lock creating deliverables and payments; no edit, acceptance or cancel after the lock; a locked row refusing a direct database update; cancel while negotiating; the lists for each party and the admin; campaign deal counts; the audit rows.
- Left open: the deal pages compare dates with the browser's clock, not Baghdad time; the terms editor offers every type on every platform and shows only a generic message when the API refuses one; "Submit content" and "Mark payment" on the Deals list lead to the read-only Work tab until THE-19 and THE-20; a closed campaign never becomes completed (C-09); deleting a user deletes their deals by cascade, which needs a decision before account deletion (N-11) is built.
