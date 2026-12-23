---
title: "THE-20 Payment status tracking"
description: "The brand marks each payment paid, the creator confirms it, and a deal completes once everything is approved and confirmed"
status: done   # briefed -> approved -> built -> in-review -> done
linear: https://linear.app/thecreatorspace/issue/THE-20
pr: https://github.com/Ri-dha/wasla/pull/59
---
# THE-20 Payment status tracking

Ninth backend slice behind the demo pages: the payments column of a deal's Work tab and the Payments page move to the API. No money moves through Wasla; it records what the two sides say happened. THE-18 already creates the `payments` rows when the terms lock; this slice adds the moves on them and finishes the deal.

## Requirements
- PRD P1 to P4 and D5. See `../../_shared/product/prd.md` § Functional requirements by feature.
- FR-25 a payment holds amount, currency, due date and state; FR-26 only the brand marks a payment paid and only the creator confirms it; FR-22 a deal completes when all deliverables are approved and all payments are confirmed; FR-27 unpaid entries past their due date are overdue; FR-09 a campaign completes when its deals have ended. See `../../_shared/product/srs.md` § Functional requirements.
- NFR-03 RLS on every table; NFR-05 rate limits on uploads.

## Scope
- In, as tasks from `../../_shared/plan/tasks.md` phases 5, 9 and 10, in this order:
  1. PY-02 the brand marks a payment paid, with an optional reference and an optional receipt file; the creator confirms it
  2. the brand takes a marked payment back; the creator reports one as not received; the system confirms one left for 14 days
  3. DL-04 the deal becomes completed when every deliverable is approved and every payment is confirmed
  4. C-09 a closed campaign becomes completed when it has at least one deal and all its deals are completed or cancelled
  5. PY-04 the payments list across the viewer's deals with state tabs and totals (owed, marked paid, confirmed, overdue)
  6. PY-07 the same list as a CSV download
  7. PY-05 the payments column of the Work tab, PY-06 the Payments page, and "Mark payment" and "Confirm payment" on the Deals list, on the API
- A receipt is a PDF, JPG or PNG up to 10 MB, readable only by the deal's two parties and admins.
- Overdue stays worked out from the due date in Baghdad time and is never stored, as THE-18 built it. The daily job of PY-03 exists only to send notices, so it moves to THE-22 with them.
- Out: notices of any kind (THE-22); disputes over a payment (THE-23); payment figures in reports (THE-39).

## Changes
- Data: one migration, the next free number. Opens the moves on `payments` in a database guard: the deal's brand moves `PENDING` to `MARKED_PAID`; the deal's creator moves `MARKED_PAID` to `CONFIRMED` or back to `PENDING` with a note; the brand moves `MARKED_PAID` back to `PENDING`; the system confirms after 14 days. A confirmed payment never changes. A `not_received_note` column and `shedlock` use for the daily job. The deal's guard gains the move to `COMPLETED`, and the campaign's the move from closed to completed, both made by the system. A new file purpose for receipts. No new table.
- API:
  - `POST /api/v1/payments/{id}/mark-paid` `{ reference?, receiptFileId? }`, `POST /api/v1/payments/{id}/confirm` → the payment; 409 `invalid_state` for a move the state does not allow; 404 `payment_not_found` to anyone who is not the right party; admins read and never act.
  - `GET /api/v1/me/payments?state=` → rows with the deal, campaign and other party, plus totals; an admin gets every payment.
  - `GET /api/v1/me/payments.csv?state=` → the same rows as a file.
  - `GET /api/v1/deals/{id}` returns what the viewer may do on each payment and the receipt.
  - Each move writes an audit row; completing a deal and a campaign writes one as system.
- Web: `payments.list`, `markPaid`, `confirm`, and the new `unmark` and `reportNotReceived`, in a new `web/src/lib/data/api/payments.ts`; the payments column, the Payments page and its download run in API mode with no redesign.

## Tests
- RLS: the creator cannot mark paid; the brand cannot confirm; nobody outside the deal reads a payment or its receipt; a confirmed payment refuses any change; a party cannot complete a deal directly.
- `PaymentMovesIT`: mark paid with and without a reference and receipt, another user's file refused, confirm, take back, not received with its note, each refused move, audit rows.
- `PaymentAutoConfirmIT`: with a fixed clock, confirmed on day 14 and not on day 13; a payment taken back or reported is not confirmed; the deal completes when the automatic confirmation was the last step.
- `DealCompletionIT`: the deal completes only when the last of both lists is done, in either order; not before; a cancelled deal never completes.
- `CampaignCompletionIT`: closed with all deals ended completes; an open campaign does not; a campaign with a deal still running does not; one with no deals does not.
- `PaymentListIT`: each tab, totals, overdue worked out with a fixed clock, the admin's view, the CSV's rows and header.
- Web: mocked-fetch tests per method; by hand in API mode: the brand marks the first payment paid with a receipt, the creator sees it and confirms, the rest of the deal is finished and it shows as completed, and the Payments page and its download match.

## Open questions
None open. Answered by Ridha on 2026-12-23:
- The brand may mark any payment paid once the deal is active or in review, whatever its trigger or due date.
- Until the creator confirms, the brand may take "marked paid" back: `POST /api/v1/payments/{id}/unmark` returns it to pending and clears the reference and receipt.
- The creator may report a marked payment as not received: `POST /api/v1/payments/{id}/not-received` `{ note }` (required, up to 500 characters) returns it to pending and keeps the note for the brand to read, until the payment is marked paid again.
- A payment left at marked paid for 14 days is confirmed by the system, recorded in the audit log as automatic. A daily job does it (ShedLock, Baghdad time, tested with a fixed clock); the number of days is a setting.

These two moves and the automatic confirmation are not in the approved designs. The payments column gains a "Take back" action for the brand, a "Not received" action with a note for the creator, the note shown to the brand, and a line saying when a marked payment will confirm itself. The demo gets the same behaviour.

## Built
Merged into `dev` in pull request 59 (PY-02, DL-04, C-09, PY-04 to PY-07).

- `V023__payment_moves.sql`: the guard and update policy on `payments`, `not_received_note`, a deal's readers reading its receipts, and completing a deal or a campaign as a system-only move (a brand could complete its own campaign by SQL before).
- As briefed, with these differences: the receipt purpose `PAYMENT_RECEIPT` already existed; the wrong side of the same deal and admins get 403, a stranger 404; "not received" also clears the reference and receipt, as taking back does; the 14 days are Baghdad calendar days, so a payment marked on day D confirms at 00:20 on D+14; the service, controller and job live in `iq.wasla.deals`, the entity in `iq.wasla.payments`; payments of cancelled deals are left out of the list; Take back and Not received are on the Work tab only.
- Completion runs in a second, system transaction right after the user's move commits, because the row-level-security context is fixed when a transaction begins. If the process stopped in between, the daily job completes the deal; a campaign has no such sweep.
- Settings: `wasla.payments.auto-confirm-days` (14), `wasla.jobs.payment-auto-confirm.cron` (00:20 Asia/Baghdad).
- The CSV has a fixed English header, UTF-8 with a byte-order mark, and guards cells that start with a formula character.
- Checked end to end against the API in Compose on 2026-12-23, from sign-up to a completed deal and campaign: who may make each move; a long reference and someone else's receipt refused; who reads the receipt; not received with its note; a confirmed payment refusing every move and a direct database update; take back; the lists and totals for each party and the admin; the CSV's header and rows; the deal staying active with work approved and a payment pending; the job confirming a payment nobody confirmed (with the wait set to 0 days and the job run every other minute for the test); the campaign completing when closed; the audit rows with the system as actor.
- Left open: the brand's next step stays "waiting for creator" while work is outstanding even if an on-start payment is pending; a closed campaign with undecided applicants completes when its deals end and those applicants can no longer be decided; the applicants page in API mode still shows empty follower columns; Compose passes none of the job settings through, so only the defaults apply there; the CSV was not opened in Excel; overdue was not seen on screen in API mode; the daily job was not seen on its real timer.
