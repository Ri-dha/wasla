---
title: "THE-38 Dashboards and Settings"
description: "Each side opens a dashboard of real numbers and things to act on, and manages their language, email, password, data export and account deletion"
status: briefed   # briefed -> approved -> built -> in-review -> done
linear: https://linear.app/thecreatorspace/issue/THE-38
pr:
---
# THE-38 Dashboards and Settings

Twelfth backend slice behind the demo pages, and the rest of the plan's phase 12: the brand and creator dashboards and the remaining sections of Settings move to the API. After this slice no page a brand or a creator uses day to day reads demo data, apart from platform stats and disputes.

## Requirements
- PRD § Privacy: a user can delete their account and data. See `../../_shared/product/prd.md` § Non-functional.
- NFR-06 users export and delete their data from Settings; NFR-03 RLS on every table; FR-03 a user sees only their own. See `../../_shared/product/srs.md`.
- FR-30 emails in the user's language: they follow the language saved here.

## Scope
- In, as tasks from `../../_shared/plan/tasks.md` phase 12, in this order:
  1. N-08 Settings: save the language; change the password; change the email
  2. N-06 brand dashboard: the numbers, "needs your attention", the newest campaigns
  3. N-07 creator dashboard: the numbers, the attention list, open campaigns in the creator's niches
  4. N-10 export my data
  5. N-11 delete my account
- Dashboards are counted from live rows on each load, with no new tables. The attention list comes from the state of things (a deliverable waiting for review, a payment overdue), not from notifications, so reading a notice does not hide work still to do. At most 10 rows, the most urgent first. "Stale accounts" stays empty until platform stats (THE-24 to THE-28).
- Password: the current one is required; every other signed-in session is signed out; the user gets an email saying it was changed.
- Email: the current password is required (one field added to the page). See the open question for when the new address takes effect.
- Export: one JSON file built on request with the account, profile, rate card, campaigns, applications, deals with their terms, deliverables and payments, the messages the user wrote, notices and settings. Files are listed by name and not embedded. Limited to 3 an hour.
- Delete: the user types their email and their password. Refused with `active_deals` while any deal is negotiating, active, in review or disputed. The account is emptied in place, not removed as a row, because removing the row would also remove the other side's deals and payments:
  - gone: email, password, name, profile text and picture, rate card, niches, the sign-up document, sessions and tokens, notices and settings, saved creators; the public profile and search no longer show them; login is refused
  - kept for the other side: completed and cancelled deals with their terms, deliverables, payments, messages and attached files; the audit log
  - the email address is free to sign up with again
- An admin account cannot be deleted from Settings.
- Out: Google sign-in link in Settings (A-10, blocked on THE-5); an admin deleting someone else's account, and raising or settling a dispute (THE-23); platform stats on the dashboards (THE-24 to THE-28); a waiting period before deletion, unless the answer below asks for one.

## Changes
- Data: one or two migrations, the next free numbers. `users` gains `password_changed_at`, `deleted_at`, a `DELETED` status and what the answer on email changes needs. No new table is expected; any that appears enables RLS in its own migration. Emptying an account runs as system code in one transaction and writes an audit row.
- API:
  - `GET /api/v1/me/dashboard/brand`, `GET /api/v1/me/dashboard/creator`: the wrong role gets 403.
  - `PUT /api/v1/me/locale`; `POST /api/v1/me/password`; `POST /api/v1/me/email`; `GET /api/v1/me` also returns when the password last changed.
  - `GET /api/v1/me/export`; `POST /api/v1/me/delete` with the password.
  - Emails in `ar`, `ckb` and `en`: password changed, email change (to both addresses), account deleted.
- Web: `dashboards.*` and the rest of `settings.*` in the data layer's API source; the two dashboards and the Settings page run in API mode with no redesign beyond the password fields named above. After deletion the user is signed out and lands on the home page.

## Tests
- `DashboardIT`: each number and each attention kind for a seeded brand and creator; nothing from another user; the wrong role refused; the suggested campaigns leave out ones already applied to, closed ones and other niches.
- `SettingsIT`: the language is saved and the next email uses it; a wrong current password is refused; a password change signs out other sessions and keeps this one; the email change rules as answered below; `email_taken`.
- `ExportIT`: the file holds the user's rows and none of another user's; the limit.
- `DeleteAccountIT`: refused per deal state; a wrong password refused; afterwards login fails, the profile is gone from search and the public page, the other side still reads the deal, its payments and messages; the email can sign up again; an admin is refused; the audit row.
- RLS: a deleted account's remaining rows are read only by the other party and admins.
- Web: mocked-fetch tests per method; by hand in API mode: both dashboards against a deal taken from application to payment, each Settings action, the export opened, and an account deleted while the other side still opens the deal.

## Open questions
For Ridha:
1. Changing the email: does the new address take effect only after the user clicks a link sent to it (the old one keeps working until then), or at once, marked unverified?
2. Deleting an account: at once, or after a waiting period in which the user can sign in to cancel?
3. Past deals of a deleted account: does the other side still see the person's name on those deals and payments, or "Deleted account"?
4. A user with open campaigns or undecided applications asks to delete: close and withdraw them automatically, or refuse until they have done it themselves?

## Built
