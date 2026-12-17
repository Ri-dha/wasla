---
title: "THE-37 Sign-up documents and account review"
description: "A new brand or creator attaches one document at sign-up and an admin approves it before they can publish or apply"
status: done   # briefed -> approved -> built -> in-review -> done
linear: https://linear.app/thecreatorspace/issue/THE-37
pr: https://github.com/Ri-dha/wasla/pull/29
---
# THE-37 Sign-up documents and account review

First backend slice behind the demo pages: real file storage, the sign-up document, the review gate and the admin's users page. It also sets the pattern every later slice follows for moving a page from dummy data to the API.

## Requirements
- Decisions of 2026-12-14 in `../../_shared/plan/decisions.md`: sign-up documents, account review. Not yet in the PRD or SRS.
- FR-02 gate before publishing or applying, FR-04 suspend. See `../../_shared/product/srs.md` § Functional requirements.
- NFR-03 RLS on every table, NFR-04 secrets from the environment, NFR-05 rate limits.
- SRS § Tech stack: object storage is SeaweedFS through the S3 API.

## Scope
- In, as tasks from `../../_shared/plan/tasks.md` phase 3, one pull request each, in this order:
  1. R-01 storage client for SeaweedFS (private bucket, created at start-up in dev)
  2. R-02 `files` table
  3. R-03 upload and private download endpoints
  4. R-04 `users.review_status` and `account_documents`
  5. R-05 sign-up takes the document; `/me` returns `reviewStatus`
  6. R-06 review gate helper (used later by publish and apply)
  7. R-07 admin API: list users, view document, approve, reject, suspend, lift suspension
  8. R-08 first admin from configuration
  9. R-12 emails: document approved, document rejected
  10. Types, then web wiring (R-09 to R-11): `apiSource` gets real `files`, `profiles.myDocument`, `profiles.submitDocument` and the `admin` user methods; the sign-up form sends the file
- Out: brand and creator profiles (THE-13); the admin overview, deals and disputes (THE-23); malware scanning of uploads (noted for THE-30).

## Changes
- Data: `V004` `files` (owner, purpose, object key, content type, size; owner and admin read, system write). `V005` `users.review_status` (`pending`, `approved`, `rejected`; new users start `pending`, existing rows become `approved`) and `account_documents` (user, kind `TRADE_LICENCE` or `NATIONAL_ID`, file, decision, note, decided by, decided at). The V002 trigger is extended so a user cannot change their own review status.
- API:
  - `POST /api/v1/files` (multipart; PDF, JPG or PNG checked by content, not by name; 10 MB; rate limited), `GET /api/v1/files/{id}` (streamed through the API; only the owner or an admin).
  - `POST /api/v1/auth/signup` becomes multipart: the JSON fields plus the document. Brand needs a trade licence, creator an ID.
  - `GET /api/v1/me` adds `reviewStatus`. `GET` and `PUT /api/v1/me/document` (replacing puts the account back in review).
  - `GET /api/v1/admin/users` (search, role, status, paged), `GET /api/v1/admin/users/{id}`, `POST .../document/approve`, `.../document/reject` (note required), `.../suspend`, `.../lift-suspension`. Each writes an audit row. Suspending revokes the user's refresh tokens.
  - First admin: created at start-up from `WASLA_ADMIN_EMAIL` when no admin exists, with no password; the admin sets one through the password-reset email.
- Web: `web/src/lib/data/apiSource.ts` (first real methods, through the generated client), `web/src/app/[lang]/signup/SignupForm.tsx` (send the file, make it required), `AuthProvider` (`reviewStatus` from `/me`). Pages are not redesigned.

## Tests
- `RowLevelSecurityIT` additions: another user cannot read a file or a document row; a user cannot set their own review status.
- `FileStorageIT` (SeaweedFS in Testcontainers): store, read back, wrong type and oversize rejected, another user gets 404.
- `AuthFlowIT`: sign-up without a document is rejected; with one, the account is `pending` and the document is stored.
- `AdminUsersIT`: non-admin gets 403; approve, reject with note, suspend (login and refresh then fail), lift; audit rows written.
- `ReviewGateTest`, `AdminBootstrapIT`, email template tests in three languages.
- Web: `apiSource` tests against a mocked client; by hand, sign up with a file, sign in as the admin, see that file, approve it.

## Open questions
None open. Answered by Ridha on 2026-12-16:
- The document is required to create an account.
- Retention of sign-up documents is left to the lawyer review (THE-34); files are kept for now.
- One first admin, from `WASLA_ADMIN_EMAIL`.
- The rejection email includes the admin's note as written.

## Built
Merged into `dev` in pull requests 26 (R-08, R-12), 27 (R-01 to R-03), 28 (R-04 to R-07) and 29 (R-09 to R-11).

- As briefed, with these differences: files live in their own `iq.wasla.files` package; admin actions are keyed by user id and return the whole user row; `PUT /api/v1/me/document` takes the file itself and derives the kind from the role; `GET /api/v1/me/document` answers 404 when there is none.
- Checked end to end against the API in Compose on 2026-12-17: sign-up refused without a document, pending with one, admin-only access to the admin API and to the document, reject needs a note, replace puts the account back in review, approve, suspension blocks login.
- Left open: a suspended user's access token works until it expires; no malware scan of uploads (THE-30); document retention (THE-34); the production bucket is created by hand (THE-29); a rate-limited large upload through the Next dev proxy shows a generic error; no retry on an expired access token in the website.
