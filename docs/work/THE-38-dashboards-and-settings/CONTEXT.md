---
title: "THE-38 Dashboards and Settings"
description: "Each side opens a dashboard of real numbers and things to act on, and manages their language, email, password, data export and account deletion"
status: done   # briefed -> approved -> built -> in-review -> done
linear: https://linear.app/thecreatorspace/issue/THE-38
pr: https://github.com/Ri-dha/wasla/pull/68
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
- Email: the current password is required (one field added to the page). The new address takes effect once confirmed.
- Export: one JSON file built on request with the account, profile, rate card, campaigns, applications, deals with their terms, deliverables and payments, the messages the user wrote, notices and settings. Files are listed by name and not embedded. Limited to 3 an hour.
- Delete: the user types their email and their password. Refused with `active_deals` while any deal is negotiating, active, in review or disputed. The account is emptied in place, not removed as a row, because removing the row would also remove the other side's deals and payments:
  - gone: email, password, name, profile text and picture, rate card, niches, the sign-up document, sessions and tokens, notices and settings, saved creators; the public profile and search no longer show them; login is refused
  - kept for the other side: completed and cancelled deals with their terms, deliverables, payments, messages and attached files; the audit log
  - the email address is free to sign up with again
- An admin account cannot be deleted from Settings.
- Out: Google sign-in link in Settings (A-10, blocked on THE-5); an admin deleting someone else's account, and raising or settling a dispute (THE-23); platform stats on the dashboards (THE-24 to THE-28).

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
None open. Answered by Ridha on 2026-12-27:
- A new email takes effect only after the user clicks the link sent to it. Until then the old address keeps working for login and email, and it gets a notice that a change was asked for. The link expires like a verification link; asking again replaces it.
- An account is emptied at once, with no waiting period and no way back. The dialog says so.
- The person's name stays on their completed and cancelled deals and those deals' payments, copied onto the deal when the account is emptied, and is removed everywhere else.
- Deleting closes what is still open: open campaigns are closed, drafts removed, undecided applicants rejected, and the creator's own undecided applications and invitations withdrawn. The dialog lists what will be closed before the user confirms. Deals in progress still block deletion.

## Built
Merged into `dev` in pull request 68 (N-06, N-07, N-08, N-10, N-11).

- Migration: `V032` adds to `users` the password date, the deleted state and the pending email; a `deleted` mark on both profile tables; the kept names on `deals`; and the functions `app.account_closures` and `app.empty_account`. No new table.
- As briefed, with these differences:
  - A wrong current password answers 403 `invalid_credentials`, not 401, so the website does not take it for an expired session.
  - A password change removes all of the user's sessions and gives this one a new cookie, instead of revoking the others: a revoked token used by another device counted as a replay and ended the kept session too.
  - An invitation a deleted brand sent and nobody answered ends as declined; there is no "withdrawn by brand" state.
  - The notices that the automatic closures send ("your application was rejected") still carry the brand's name; older notices not about a deal lose it.
  - The creator's public handle is replaced, since it was made from the name. Every file of the user that no deal holds is deleted, including uploads never attached.
  - A brand's export leaves out its applicants' pitches and prices: those are the applicants' data.
  - Suggested campaigns are capped at 4, newest first. "Closing this week" means within 7 days. New applicants on a closed campaign still count, since they can still be decided.
- Access tokens of a deleted account are refused from a list held in memory and refilled at start-up, so it assumes one API instance, like the rate limiter.
- New endpoints beyond the brief: `GET /api/v1/me/delete-preview` (what will be closed) and `POST /api/v1/auth/confirm-email-change`; the website's `/confirm-email` page uses the second.
- Checked end to end against the API in Compose on 2026-12-27:
  - Dashboards: every number and attention row at each step from publishing to an overdue payment, for both sides; wrong roles refused; another brand sees nothing; suggestions leave out other niches and campaigns already applied to.
  - Settings: the language saved and used by the next email; password change with its refusals, the old password and another session refused afterwards; email change with its refusals, the old address working until the link is used, the link used once only; the app's database role cannot change its own email directly.
  - Export: only the user's rows, no password, token or another person's pitch or address; the fourth request in an hour refused.
  - Delete: refused with a deal in progress, for an admin and with a wrong password; afterwards login and the old access token refused, campaigns closed, the draft gone, the applicant rejected, the invitation ended, nothing of the user's left in tokens, notices, documents or files; the creator still reads the deal, payments, thread and CSV with the brand's name; the name gone from applications; the same email signing up again; a deleted creator gone from search and the public page; audit rows.
- Left open: the delete dialog, export download and Kurdish pages were not clicked through by me in a browser (the build agent clicked the brand's deletion and both dashboards); real email delivery; the Arabic and Kurdish texts need a native review; a creator has no attention row for a payment owed to them that is overdue.
