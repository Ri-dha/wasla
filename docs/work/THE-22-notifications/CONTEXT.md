---
title: "THE-22 Notifications: in-app and email"
description: "Each side hears about what happens to their applications and deals, in the bell and by email, and chooses which emails to get"
status: done   # briefed -> approved -> built -> in-review -> done
linear: https://linear.app/thecreatorspace/issue/THE-22
pr: https://github.com/Ri-dha/wasla/pull/65
---
# THE-22 Notifications: in-app and email

Eleventh backend slice behind the demo pages: the bell, the Notifications page and the email toggles in Settings move to the API, and emails go out for the events of a deal. Earlier slices recorded each event and removed every sentence claiming a notice had been sent; this slice sends them.

The plan's phase 12 is too large for one slice. This brief takes notifications. The dashboards (N-06, N-07) and the rest of Settings (N-08, N-10, N-11: language, email and password changes, export, account deletion) follow as the next slice.

## Requirements
- PRD N1. See `../../_shared/product/prd.md` § Functional requirements by feature.
- FR-30 an in-app and an email notice for each event in PRD N1, and users turn emails off per event type; FR-13 and FR-14 the creator and the brand hear of each decision; FR-27 both sides hear when a payment is overdue. See `../../_shared/product/srs.md` § Functional requirements.
- NFR-03 RLS on every table.

## Scope
- In, as tasks from `../../_shared/plan/tasks.md` phases 10 and 12, in this order:
  1. N-01 `notifications` table with RLS: a user reads and marks only their own
  2. N-02 a notification for each event, written with the event:
     - applications: received (brand), shortlisted, accepted, rejected (creator)
     - invitations: received (creator), accepted, declined (brand)
     - terms: changed, accepted, locked (the other side)
     - deliverables: submitted (brand), approved, changes requested (creator)
     - payments: marked paid, taken back (creator), not received, confirmed, confirmed automatically (brand), overdue (both)
     - deal cancelled (the other side), deal completed (both)
     - a new message (the other side)
     - account approved, account rejected (the user); an account to review (admins)
  3. N-03 `notification_prefs` with RLS, and an email for each event in the recipient's language, unless they turned that kind off
  4. PY-03 the overdue notice the day after a payment's due date, once per payment; a reminder to the brand three days before the due date; a reminder to the creator three days before a marked payment confirms itself; the grouped application email
  5. N-04 list, unread count, mark one read, mark all read
  6. N-05 the Notifications page and the bell with its count; N-09 the email toggles in Settings
- A notification links to the page where the thing can be acted on.
- The sentences removed in earlier slices ("The brand has been notified" and the like) come back where they are now true.
- In-app notices cannot be turned off; emails can, per kind. Account emails (verify, reset, approved, rejected) are always sent.
- Emails go through the existing background sender, so a mail failure never fails the action that caused it.
- Out: dashboards and the other Settings sections (next slice); push notifications; SMS and WhatsApp; a weekly summary email; notices for disputes (THE-23) and stale stats (THE-24 to THE-28).

## Changes
- Data: two migrations, the next free numbers. `notifications` (user, kind, parameters as JSON, links to the campaign, application, deal or payment, read at, created at) and `notification_prefs` (user, kind, email on or off; no row means on). What a reminder or a grouped email has already sent is recorded on the rows it concerns. RLS in each table's own migration: own rows only; only system code writes notifications.
- API:
  - `GET /api/v1/me/notifications?page=` newest first; `GET /api/v1/me/notifications/unread-count`; `POST /api/v1/me/notifications/{id}/read`; `POST /api/v1/me/notifications/read-all`.
  - `GET` and `PUT /api/v1/me/notification-prefs`.
  - Email templates for each kind in `ar`, `ckb` and `en`, with a link back to the page and a line saying where to turn that kind off.
- Web: `notifications.*` in a new `web/src/lib/data/api/notifications.ts`, `settings.getNotificationPrefs` and `setNotificationPrefs`; the bell, the Notifications page and the email toggles run in API mode with no redesign. The bell's count refreshes every 60 seconds and on focus.

## Tests
- RLS: a user reads and marks only their own notifications and prefs; a user cannot write a notification.
- `NotificationEventsIT`: one test per event above: the right recipient, kind, parameters and link, and nothing for the person who did it.
- `NotificationEmailIT`: an email per kind in each language; a kind turned off sends no email and still writes the in-app notice; account emails ignore prefs; a failing mail sender does not fail the action.
- `ReminderJobIT`: with a fixed clock: the overdue notice on the day after the due date, once, to both sides, none for a payment already marked paid; the due reminder three days before, once, to the brand only; the confirm reminder three days before, once, none after the creator confirmed or reported; the grouped application email with the right count, and a single application sending only the immediate one.
- `MessageEmailIT`: the first unread message emails, the next ones do not, and after the thread is opened the next message emails again.
- `NotificationApiIT`: the list, paging, unread count, mark one and mark all.
- Web: mocked-fetch tests per method; by hand in API mode: a creator applies and the brand's bell shows it without reloading, the notice opens the applicants page, the email appears in the API log in the brand's language, and turning the kind off stops the email and keeps the notice.

## Open questions
None open. Answered by Ridha on 2026-12-26:
- A new message emails the other side only when it is the first unread message in that thread; further messages send nothing until the person has opened the thread. Each message still shows in the bell as one notice per thread, updated in place.
- The first application to a campaign emails the brand at once. Further applications to that campaign within the hour are collected and sent as one "N new applications" email when the hour ends. Each application always has its own in-app notice.
- The brand is reminded once, three days before a payment's due date, if it is not yet marked paid. The overdue notice the day after the due date stays.
- When a payment is marked paid the creator's notice states the date it will confirm itself, and the creator is reminded once three days before that date if they have neither confirmed it nor reported it.

The grouped application email and the two reminders run from one job that wakes every 15 minutes (ShedLock, tested with a fixed clock); each reminder is sent once and recorded so a restart cannot send it twice.

## Built
Merged into `dev` in pull request 65 (N-01 to N-05, N-09, PY-03).

- Migrations: `V028` notifications, `V029` the triggers that write a notice in the same transaction as each event, `V030` notification prefs, `V031` the marks the reminder job keeps on payments and campaigns.
- As briefed, with these differences: prefs are per topic (applications, terms, deliverables, payments, messages), matching the five switches on the page, not per kind; when one side's acceptance locks the terms the other side gets "terms locked" and no separate "terms accepted"; account approved and rejected are emailed by the existing account mailer, so their notices carry no second email; five kinds were added (payment taken back, not received, confirmed automatically, due soon, confirm soon).
- Emails are sent after the request that caused the notice, by a wake-up on the mail executor; notices written by jobs are emailed at the next reminder run, up to 15 minutes later. An ordinary email is retried after 5 minutes, three times at most. A grouped or held application email is marked sent before sending, so it goes out at most once.
- Settings: `wasla.jobs.notification-reminders.cron` (every 15 minutes), `wasla.notifications.email-enabled`, `application-email-window` (1 hour), `due-reminder-days` (3), `confirm-reminder-days` (3), `email-retry-after`, `email-max-attempts`.
- Checked end to end against the API in Compose on 2026-12-26, with the job run every minute and the windows shortened for the test: the notice and its recipient for every event from sign-up to a completed deal, and none for the person who acted; read one, read all, someone else's refused; one notice and one email for three messages and a new one after the thread was read; the first application emailed at once and the next two as one grouped email; a topic turned off keeping the notice and sending no email; the due and confirm reminders once each; the overdue notice once to each side and none for a payment already marked paid (due dates moved by hand with the guard off); no payment reference in any email.
- Left open: an admin gets one email per sign-up, ungrouped; emails follow the language chosen at sign-up until Settings can save a language (N-08); Compose passes none of the new settings through; the email link was not followed in a browser; Kurdish and phone width were not viewed; the Arabic and Kurdish texts need a native review.
