---
description: How a notice is written and emailed, who gets one, and how reminders run
---
# Notifications

- A notice is a row in `notifications`, written by a database trigger in the same transaction as
  the event (`V029`). A slice that adds an event adds its trigger there, its kind to the web
  `NotificationKind`, its text to the three dictionaries and its email template
  (`email.notice.<kind>.*` in `messages_*.properties`).
- The person who did the thing never gets a notice for it. A user reads and marks only their own;
  only system code writes one; none is ever deleted by the application.
- New messages share one notice per user and deal while it is unread; opening the thread marks it
  read.
- Email follows the notice: sent after the request that caused it, in the recipient's saved
  language, unless they turned that topic off in `notification_prefs` (no row means on). Account
  emails ignore the switches. A mail failure never fails the action; it is retried by the job.
- An email carries a link to the page, never a file, a payment reference, a receipt or another
  user's address, and at most 140 characters of a message.
- `NotificationReminderJob` runs every 15 minutes: overdue the day after a due date, due soon and
  confirm soon three days ahead, the grouped application email, and emails still waiting. Each
  reminder is recorded on the row it concerns, so it is sent once.

Source: `api/src/main/java/iq/wasla/notifications/`, `V028` to `V031`,
`web/src/lib/data/api/notifications.ts`.
