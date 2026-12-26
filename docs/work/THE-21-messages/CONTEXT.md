---
title: "THE-21 Message thread per deal"
description: "The two sides of a deal write to each other in one thread, with attachments, alongside a line for each thing that happens to the deal"
status: done   # briefed -> approved -> built -> in-review -> done
linear: https://linear.app/thecreatorspace/issue/THE-21
pr: https://github.com/Ri-dha/wasla/pull/62
---
# THE-21 Message thread per deal

Tenth backend slice behind the demo pages: the Messages tab of a deal moves from "not available yet" to the API.

## Requirements
- PRD D6. See `../../_shared/product/prd.md` § Functional requirements by feature.
- FR-23 each deal has a message thread with attachments up to 10 MB each; FR-03 only the deal's parties and admins read it. See `../../_shared/product/srs.md` § Functional requirements and § Data requirements.
- NFR-03 RLS on every table; NFR-05 rate limits on sending and uploading.

## Scope
- In, as tasks from `../../_shared/plan/tasks.md` phase 11, in this order:
  1. M-01 `messages` table with RLS: the deal's two parties read and add, an admin reads only while the deal is disputed, nobody changes or deletes a message
  2. M-02 send and list: text up to 2,000 characters, up to 5 attachments of 10 MB each, oldest first, in pages
  3. M-03 a system line in the thread for each event on the deal: terms edited, accepted and locked; a deliverable submitted, approved or sent back; a payment marked paid, taken back, reported not received, confirmed or confirmed automatically; the deal cancelled or completed
  4. Unread: each side's last-read point per deal, an unread count per deal and in total
  5. M-04 the Messages tab: thread, composer, attachments
  6. M-05 the thread refreshes when the tab regains focus and every 15 seconds while open; an unread count on the Deals item in the navigation and on each deal in the list
- System lines are written from this slice on. Events that happened before it are not added to older threads.
- An attachment is readable by whoever may read the thread.
- Out: notices by email or in the bell for a new message (THE-22); live delivery without polling; editing or deleting a message; reactions, replies and typing marks; translation of what people write.

## Changes
- Data: two migrations, the next free numbers. `messages` (deal, kind user or system, author, body, the system event and its parameters as JSON, created at) with a join to its attachment files; `deal_read_marks` (deal, user, last read at). RLS in each table's own migration; a message row can never be updated or deleted by the application; system lines are written only by system code. A deal's readers may read its attachments.
- API:
  - `GET /api/v1/deals/{id}/messages?before=&limit=` → the thread, oldest first, system lines included; reading marks the thread read.
  - `POST /api/v1/deals/{id}/messages` `{ body, attachmentFileIds? }` → the message; a message needs text or an attachment; rate limited.
  - `GET /api/v1/me/deals` and `GET /api/v1/deals/{id}` return the viewer's unread count; `GET /api/v1/me/unread-messages` returns the total.
  - 404 `deal_not_found` to anyone who may not read the thread, an admin on an undisputed deal included.
- Web: `messages.list` and `send` in a new `web/src/lib/data/api/messages.ts`; the Messages tab, the unread counts and the refresh run in API mode with no redesign.

## Tests
- RLS: a third brand and a third creator read no message and no attachment; an admin reads them only on a disputed deal; a party cannot write a system line, change or delete a message, or write as the other side; a read mark belongs to its user.
- `MessageThreadIT`: the opening line for both kinds of deal and for an existing deal, send with and without attachments, a wrong file type refused, sending refused once the deal has ended, another user's file refused, the limits, the order and paging, an empty message refused, the rate limit.
- `SystemLinesIT`: one line per event listed above, with its parameters, in order with the messages around it.
- `UnreadIT`: counts per deal and in total, cleared by reading, a system line counts for both sides, your own message does not count for you.
- Web: mocked-fetch tests per method; by hand in API mode with two browsers: one side sends a message with an attachment and the other sees it within 15 seconds without reloading, the unread count appears and clears, and a system line appears when a payment is marked paid.

## Open questions
None open. Answered by Ridha on 2026-12-26:
- The two sides write while the deal is negotiating, active or in review. Once it is completed or cancelled the thread is read-only: sending answers 409 `invalid_state` and the composer is replaced by a line saying so. System lines for the ending itself are still written.
- Attachments are JPG, PNG or PDF, up to 10 MB each, five per message.
- An admin reads a thread and its attachments only while the deal is disputed, and each opening writes an audit row. Disputes arrive with THE-23, so until then no admin reads any thread; the rule is built and tested now by setting a deal to disputed in a test.
- A thread opens with a system line: for a deal from an application, the creator's pitch and proposed price; for a deal from an invitation, that the creator accepted it and at what price. Deals that already exist get the same opening line, dated when the deal was created.

## Built
Merged into `dev` in pull request 62 (M-01 to M-05).

- Migrations: `V024` messages, `V025` message attachments, `V026` deal read marks, `V027` the triggers that write system lines in the same transaction as the move. A party cannot write a system line.
- Unread was changed from the brief's "a system line counts for both sides": a message or line the viewer or the viewer's side caused never counts for them, a line nobody authored (terms locked, automatic confirmation, deal completed) counts for both, and the opening line counts for nobody. An admin always has 0.
- As briefed otherwise, with these differences: four migrations, not two; `messages.list` answers `{messages, hasMore}` and pages backwards with `before`; a disputed deal is read-only for its parties too; an admin no longer reads every message attachment, only those of a disputed deal's thread; three system events were added for the payment moves of THE-20; the upload rules already limited `MESSAGE_ATTACHMENT` to JPG, PNG and PDF.
- Settings: `wasla.messages.per-minute` (30 per user); the limit counts refused sends too.
- Checked end to end against the API in Compose on 2026-12-26: the opening line for an application and for an invitation; who reads a thread and an attachment, an admin only after the deal was set to disputed by hand, with its audit row; each refused send; a GIF, six files, someone else's file and a file used twice refused; text kept as text; a system line for every move from a terms edit to the deal completing, in order; the unread rules for own, other-side and unauthored lines; paging; sending refused on a completed, a cancelled and a disputed deal; deleting a message refused for the application's database role.
- Left open: the window-focus refresh, Kurdish, a PDF attachment and the admin's view were not seen in a browser; the two-browser check was not repeated after the unread change; no notice outside the thread until THE-22; Compose does not pass the rate-limit setting through.
