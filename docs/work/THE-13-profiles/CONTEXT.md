---
title: "THE-13 Brand and creator profiles"
description: "A brand and a creator fill in their profile, a creator sets a rate card, and a creator's profile has a shareable public link"
status: done   # briefed -> approved -> built -> in-review -> done
linear: https://linear.app/thecreatorspace/issue/THE-13
pr: https://github.com/Ri-dha/wasla/pull/35
---
# THE-13 Brand and creator profiles

Second backend slice behind the demo pages. Brands and creators get real profiles, creators get a rate card, and three pages move from dummy data to the API: the brand profile, the creator profile editor and the public creator profile.

## Requirements
- PRD A3, A4, A6. See `../../_shared/product/prd.md` § Functional requirements by feature.
- FR-05 creator profile fields and rate card; FR-03 access by role. See `../../_shared/product/srs.md` § Functional requirements and § Data requirements (access rules for `creator_profiles`, `rate_cards`, `brand_profiles`).
- NFR-03 RLS on every table.

## Scope
- In, as tasks from `../../_shared/plan/tasks.md` phase 4, one pull request per group, in this order:
  1. P-01 reference lists: niches, industries, Iraqi cities, languages, each with a label in three languages (seeded from the lists the demo already uses), one read endpoint
  2. P-02 to P-04 brand profile: table, API, page
  3. P-05, P-06, P-09 creator profile: table, API, editor page
  4. P-07, P-08, P-10 rate card: table, API, editor section
  5. P-11, P-12 public creator profile by handle, with the on/off switch
  6. P-13 profile completeness
- A profile row is created with the account at sign-up (the name typed at sign-up becomes the brand name or the creator's display name); a migration creates profiles for accounts that already exist.
- Out: connected platforms and stats on the profile (THE-24 to THE-28: the API returns no accounts and "not verified" until then); "saved" and "invited" marks for a viewing brand (THE-17, THE-16); the dashboards (THE-22); translated versions of a profile's text (one language, as typed).

## Changes
- Data: `V006` reference tables. `V007` `brand_profiles` (user, name, contact name, logo file, website, industry, country, city, description). `V008` `creator_profiles` (user, display name, person name, photo file, bio, country, city, public handle unique, public link on/off) with `creator_profile_niches` (1 to 3 enforced) and `creator_profile_languages`. `V009` `rate_cards` (creator, platform, format, price in whole IQD as bigint, quantity; one row per platform and format). RLS per the SRS table: brand profiles readable by everyone signed in, writable by their owner; creator profiles and rate cards readable by everyone signed in when the account is active, writable by their owner; admins all.
- API:
  - `GET /api/v1/reference` (public, cacheable).
  - `GET` and `PUT /api/v1/me/brand-profile`; `GET /api/v1/brands/{id}`.
  - `GET` and `PUT /api/v1/me/creator-profile`; `GET /api/v1/creators/{id}`; `PUT /api/v1/me/creator-profile/public-link` `{enabled}`.
  - `GET`, `POST /api/v1/me/rate-cards`; `PUT`, `DELETE /api/v1/me/rate-cards/{id}`.
  - `GET /api/v1/public/creators/{handle}` (no sign-in; 404 when the link is off or the account is not active).
  - Logos and photos are uploaded through the existing `POST /api/v1/files` and attached by file id; the API checks the file belongs to the caller and has the right purpose. `GET /api/v1/files/{id}` serves files with purpose `LOGO` or `AVATAR` to anyone, signed in or not; every other purpose stays owner-or-admin.
  - Sign-up creates the profile row in the same transaction.
- Web: `web/src/lib/data/api/{reference,profiles}.ts` added to `apiSource`; logos and photos load as plain public URLs; the three pages run in API mode with no redesign.

## Tests
- RLS tests per table: another user cannot change a profile or a rate card; a signed-out reader gets nothing through the tables; an admin reads all.
- `BrandProfileIT`, `CreatorProfileIT` (1 to 3 niches, unknown reference ids rejected, someone else's file rejected), `RateCardIT` (duplicate platform and format rejected, whole dinars only), `PublicCreatorIT` (link off, suspended and unapproved accounts answer 404; no email or private field in the response), `ProfileCompletenessTest`.
- Sign-up creates a profile; the backfill migration is tested on a database with existing users.
- Web: mocked-fetch tests for each new `apiSource` method; by hand in API mode: edit and save both profiles with a logo and a photo, build a rate card, open the public link signed out.

## Open questions
None open. Answered by Ridha on 2026-12-17:
- Until an admin approves the account, only the creator and admins see the creator's profile; the same holds while an account is suspended.
- The public profile link is on by default once the account is approved; the creator can switch it off.
- Logos and profile photos are public images; sign-up documents stay private.
- The public handle is generated once from the display name and does not change.

## Built
Merged into `dev` in pull requests 33 (P-01 and the shared seams), 34 (P-02 to P-04) and 35 (P-05 to P-13).

- As briefed, with these differences: logos and photos are served from `GET /api/v1/public/files/{id}`, a separate public path, instead of opening `/api/v1/files/{id}`; `/brands/{id}` and `/creators/{id}` take the profile id; saving a profile also updates the account's display name; rate formats are limited to what each platform offers; profile photos accept JPG and PNG only.
- Sign-up creates profiles through `AccountCreatedHook`, so `AuthService` did not change per profile type.
- Checked end to end against the API in Compose on 2026-12-17: profiles exist after sign-up; generated handles (`ali-eats`, `ali-eats-2`, `creator` for an Arabic name); validation of niches, website, rates and file ownership; a logo loads signed out; a creator's profile is hidden from brands and anonymous visitors while in review, visible after approval with no email in the response, hidden again with the link off or the account suspended.
- Left open: stats and connected platforms (THE-24 to THE-28); saved and invited marks (THE-16, THE-17); no hint for a creator in review that the public link works after approval; an unapproved brand can read an approved creator; `personName` cannot be set.
