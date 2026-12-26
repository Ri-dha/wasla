---
title: "THE-21 Message thread per deal"
description: "The two sides of a deal write to each other in one thread, with attachments, alongside a line for each thing that happens to the deal"
status: briefed   # briefed -> approved -> built -> in-review -> done
linear: https://linear.app/thecreatorspace/issue/THE-21
pr:
---
# THE-21 Message thread per deal

Tenth backend slice behind the demo pages: the Messages tab of a deal moves from "not available yet" to the API.

## Requirements
- PRD D6. See `../../_shared/product/prd.md` § Functional requirements by feature.
- FR-23 each deal has a message thread with attachments up to 10 MB each; FR-03 only the deal's parties and admins read it. See `../../_shared/product/srs.md` § Functional requirements and § Data requirements.
- NFR-03 RLS on every table; NFR-05 rate limits on sending and uploading.

## Scope
- In, as tasks from `../../_shared/plan/tasks.md` phase 11, in this order:
  1. M-01 `messages` table with RLS: the deal's two parties read and add, admins read, nobody changes or deletes a message
  2. M-02 send and list: text up to 2,000 characters, up to 5 attachments of 10 MB each, oldest first, in pages
  3. M-03 a system line in the thread for each event on the deal: terms edited, accepted and locked; a deliverable submitted, approved or sent back; a payment marked paid, taken back, reported not received, confirmed or confirmed automatically; the deal cancelled or completed
  4. Unread: each side's last-read point per deal, an unread count per deal and in total
  5. M-04 the Messages tab: thread, composer, attachments
  6. M-05 the thread refreshes when the tab regains focus and every 15 seconds while open; an unread count on the Deals item in the navigation and on each deal in the list
- System lines are written from this slice on. Events that happened before it are not added to older threads.
- An attachment is readable only by the deal's two parties and admins.
- Out: notices by email or in the bell for a new message (THE-22); live delivery without polling; editing or deleting a message; reactions, replies and typing marks; translation of what people write.

## Changes
- Data: two migrations, the next free numbers. `messages` (deal, kind user or system, author, body, the system event and its parameters as JSON, created at) with a join to its attachment files; `deal_read_marks` (deal, user, last read at). RLS in each table's own migration; a message row can never be updated or deleted by the application; system lines are written only by system code. A deal's readers may read its attachments.
- API:
  - `GET /api/v1/deals/{id}/messages?before=&limit=` → the thread, oldest first, system lines included; reading marks the thread read.
  - `POST /api/v1/deals/{id}/messages` `{ body, attachmentFileIds? }` → the message; a message needs text or an attachment; rate limited.
  - `GET /api/v1/me/deals` and `GET /api/v1/deals/{id}` return the viewer's unread count; `GET /api/v1/me/unread-messages` returns the total.
  - 404 `deal_not_found` to anyone who is not a party or an admin.
- Web: `messages.list` and `send` in a new `web/src/lib/data/api/messages.ts`; the Messages tab, the unread counts and the refresh run in API mode with no redesign.

## Tests
- RLS: a third brand and a third creator read no message and no attachment; a party cannot write a system line, change or delete a message, or write as the other side; a read mark belongs to its user.
- `MessageThreadIT`: send with and without attachments, another user's file refused, the limits, the order and paging, an empty message refused, the rate limit.
- `SystemLinesIT`: one line per event listed above, with its parameters, in order with the messages around it.
- `UnreadIT`: counts per deal and in total, cleared by reading, a system line counts for both sides, your own message does not count for you.
- Web: mocked-fetch tests per method; by hand in API mode with two browsers: one side sends a message with an attachment and the other sees it within 15 seconds without reloading, the unread count appears and clears, and a system line appears when a payment is marked paid.

## Open questions
- Until when can the two sides write in a deal's thread?
- What may be attached?
- May admins read deal threads?
- Should the first message in a thread be seeded from the creator's pitch?

## Built
