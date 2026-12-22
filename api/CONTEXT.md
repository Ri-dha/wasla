# api - the Spring Boot API

A modular monolith: one package per domain under `src/main/java/iq/wasla/`. Build and test from this folder with `./mvnw verify` (needs Docker for Testcontainers).

## Modules

| Package | State | What it is |
|---|---|---|
| `accounts` | live | sign-up with the review document, login, JWT + refresh cookie, email verification (THE-10); review status, `account_documents`, `/me/document` and the `AccountGate` for publish and apply (THE-37) |
| `common` | live | RLS transaction manager, security, rate limiting, logging, API errors, mail sender (`common/mail`), object storage client for SeaweedFS (`common/storage`) |
| `files` | live | upload and private download of PDF, JPEG and PNG files; `files` table (THE-37); logos and profile photos served to anyone at `/api/v1/public/files/{id}`, `FileService.requireOwnedFile` to attach a file by id (THE-13) |
| `reference` | live | niches, industries, Iraqi cities, languages and countries with labels in three languages; `GET /api/v1/reference` and `ReferenceData` to check ids (THE-13 P-01) |
| `profiles` | live | brand profiles, created at sign-up, `/api/v1/me/brand-profile` and `/api/v1/brands/{id}` (THE-13 P-02..P-03); creator profiles (`Creator*`): profile made at sign-up with a fixed public handle, `/me/creator-profile`, `/creators/{id}`, the rate card under `/me/rate-cards`, the public page `/public/creators/{handle}`, completeness (THE-13 P-05 to P-13); creator search `GET /api/v1/creators` for brands and admins, and a brand's saved creators under `/api/v1/me/saved-creators` (THE-17) |
| `campaigns` | partly live | live: the brand's side of campaigns: drafts, publish behind the `AccountGate`, edit, close, `/api/v1/me/campaigns`, the admin's close, `CampaignStateMachine` for every state move (THE-14); the creator's side: browse `GET /api/v1/campaigns`, `/api/v1/campaigns/{id}` for the owner, admins and creators, apply `POST /api/v1/campaigns/{id}/applications`, `/api/v1/me/applications` and withdraw, the `applications` table (THE-15); the brand's review: the applicant list `GET /api/v1/me/campaigns/{id}/applications`, shortlist, unshortlist, accept and reject under `/api/v1/me/applications/{id}/`, real applicant counts on campaigns (THE-16); invitations: `POST /api/v1/me/campaigns/{id}/invitations`, the creator's `accept-invitation` and `decline-invitation` under `/api/v1/me/applications/{id}/` (THE-17); not built: the deal an accepted application or invitation leads to (THE-18) |
| `deals` | not built | deals, terms, deliverables, messages (THE-18, THE-19, THE-21) |
| `payments` | not built | payment status tracking in IQD (THE-20) |
| `notifications` | not built | in-app and email notifications (THE-22) |
| `admin` | partly live | live: users list, document approve and reject, suspend and lift under `/api/v1/admin/users` (THE-37); not built: overview, deals, disputes (THE-23) |
| `stats` | not built | platform connections and daily snapshots (THE-24..THE-28) |

"Not built" packages hold only a `package-info.java` that marks the boundary. Don't call into them or treat them as existing behaviour.

## Where things go

- Migrations: `src/main/resources/db/migration/V0NN__<what>.sql`, never edit a merged one.
- Server messages: `src/main/resources/messages_{ar,ckb,en}.properties`.
- Integration tests extend `src/test/java/iq/wasla/IntegrationTest.java` and end in `IT`.

Rules: [tenancy-rls](../docs/_shared/conventions/tenancy-rls.md), [auth](../docs/_shared/conventions/auth.md), [testing](../docs/_shared/conventions/testing.md).
