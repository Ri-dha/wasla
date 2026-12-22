---
title: "THE-17 Creator search with filters, sort and invite"
description: "A brand finds creators, saves the ones it likes and invites them to an open campaign; the creator accepts or declines"
status: done   # briefed -> approved -> built -> in-review -> done
linear: https://linear.app/thecreatorspace/issue/THE-17
pr: https://github.com/Ri-dha/wasla/pull/49
---
# THE-17 Creator search with filters, sort and invite

Sixth backend slice behind the demo pages: the Find creators page, the saved shortlist and invitations move from dummy data to the API.

## Requirements
- PRD S1 to S3 and C6. See `../../_shared/product/prd.md` § Functional requirements by feature.
- FR-14 a brand invites a creator to an open campaign and the creator accepts or declines; FR-15 search filters; FR-16 suspended creators never appear. See `../../_shared/product/srs.md` § Functional requirements.
- NFR-02 search answers in under 1 second with 10,000 creators; NFR-03 RLS on every table; NFR-05 rate limits.

## Scope
- In, as tasks from `../../_shared/plan/tasks.md` phases 6 and 7, in this order:
  1. S-01 search API: text, niche, country, language and highest starting price; newest first; 12 per page; only approved, active creators
  2. S-02 indexes, a seed of 10,000 creators for tests, and a timing test under 1 second
  3. S-03 `saved_creators` table with RLS, save, unsave, and the saved list
  4. AP-12 invitations: the brand invites a creator to one of its open campaigns; the creator accepts (naming a price, or the campaign's lower budget) or declines
  5. S-04 to S-06 the Find creators page, the invite dialog (from search and from a creator's page) and the saved shortlist on the API
  6. AP-13 the invitation card on My applications, the invited state on campaign cards, and the Invited tab on the brand's campaign page
- Inviting sits behind the same gate as publishing: the brand's email is verified and its account approved.
- An invitation can be accepted only while the campaign is open. Accepting records the decision, as accepting an application does; the deal comes with THE-18.
- Out: the platform, follower and engagement filters, sorting by followers or engagement, and "verified first" (THE-24 to THE-28); deals (THE-18); notices to either side (THE-22).

## Changes
- Data:
  - `V014` `saved_creators` (brand, creator profile, saved at; one row per pair) with RLS in the same migration: a brand reads and writes only its own rows; a creator never sees who saved them.
  - `V015` the invitation moves in the `applications` guard: the campaign's brand inserts `INVITED` rows with origin `INVITATION` on its own open campaign; the invited creator moves `INVITED` to `ACCEPTED` or `DECLINED`. Search indexes on creator profiles.
- API:
  - `GET /api/v1/creators?text=&niche=&country=&language=&priceMax=&saved=&page=` → a page of creator cards, each with whether the brand saved them. Brands and admins only.
  - `PUT` and `DELETE /api/v1/me/saved-creators/{creatorId}`; `GET /api/v1/me/saved-creators`.
  - `POST /api/v1/me/campaigns/{id}/invitations` `{ creatorId }` → 409 `already_applied` if that creator already has an invitation or application there; 409 `invalid_state` if the campaign is not open; rate limited.
  - `POST /api/v1/me/applications/{id}/accept-invitation` `{ proposedPrice? }` and `.../decline-invitation` for the creator.
  - `GET /api/v1/me/applications` returns invitations; the brand's applicant list answers `tab=invited`; campaign counts include `invited`.
- Web: `creators.search`, `save`, `unsave`, `listSaved` in a new `web/src/lib/data/api/creators.ts`; `applications.invite`, `acceptInvitation`, `declineInvitation`; the pages named above run in API mode with no redesign. "Invitation declined. The brand has been notified." becomes "Invitation declined."

## Tests
- RLS: a brand cannot read or change another brand's saved list; a creator cannot read any; a brand cannot invite to another brand's campaign; only the invited creator can accept or decline.
- `CreatorSearchIT`: each filter, paging, saved flag, suspended and unapproved creators absent, a creator calling search gets 403.
- `CreatorSearchTimingIT`: 10,000 seeded creators, a filtered search under 1 second (NFR-02).
- `InvitationIT`: the gate, an open campaign only, one row per campaign and creator, accept with and without a price, decline, accept after the campaign closed refused, the rate limit, audit rows.
- Web: mocked-fetch tests per method; by hand in API mode: a brand searches, saves a creator, invites them, the creator sees the invitation and accepts, and the brand sees them under Invited then Accepted.

## Open questions
None open. Answered by Ridha on 2026-12-21:
- In API mode the pages hide the platform, follower and engagement filters and sorts, and the "verified first" line, on Find creators and on the applicants page. They return with THE-24 to THE-28. The demo keeps them.
- A brand still in review can search, open creator pages and save creators; it cannot invite until approved.
- After a decline the brand cannot invite that creator to that campaign again, but the creator may apply while the campaign is open; the declined row becomes the application.
- A brand may send 20 invitations a day; the next one answers 429 with a clear message.

## Built
Merged into `dev` in pull request 49 (S-01 to S-06, AP-12, AP-13).

- As briefed, with these differences: the migrations are `V014` search indexes, `V015` `saved_creators`, `V016` invitations; search takes a `pageSize` (the page asks for 6); accepting an invitation sits behind the same gate as applying; the daily limit is `wasla.invitations.per-day` and counts only invitations sent; the demo now also lets a declined creator apply.
- Search at 10,000 seeded creators answered in 156 to 410 ms across runs (NFR-02 allows 1 second).
- In API mode a `hasCreatorStats` flag from the data layer hides the stats filters, sorts and the "verified first" line on Find creators and the applicants page.
- Copy changed in all three languages where it claimed a notice was sent or a deal had opened.
- Checked end to end against the API in Compose on 2026-12-22: who may search, each filter, a pending and a suspended creator absent, save and unsave, the invitation gate, one row per campaign and creator, accept with a bad price and with none, decline then apply in the same row, no acceptance after the campaign closed, the daily limit, and the audit rows.
- Left open: a declined-then-applied row keeps origin `invitation`, so the creator's panel still reads "Your invitation"; an invitation to a closed campaign stays on the creator's page with an Accept button that answers 409; a brand invited twice reads the creator-worded `already_applied` text; cards still show "Unverified" and empty follower figures until THE-24 to THE-28; `V014` needs the `pg_trgm` extension; the invitation limit is in memory and resets on restart; search cost is dominated by the per-row visibility check and needs another approach well before 100,000 creators.
