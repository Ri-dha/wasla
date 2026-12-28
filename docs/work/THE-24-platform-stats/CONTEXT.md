---
title: "THE-24 Platform stats: connect, daily sync and verified numbers"
description: "A creator connects a platform account, Wasla reads its numbers every day, and brands see verified stats on profiles, in search and on applicants"
status: briefed   # briefed -> approved -> built -> in-review -> done
linear: https://linear.app/thecreatorspace/issue/THE-24
pr:
---
# THE-24 Platform stats: connect, daily sync and verified numbers

Fifteenth backend slice behind the demo pages, covering THE-24 and THE-25 together: everything about platform stats except the three real platform adapters, which wait for the platform apps (THE-4, THE-5, THE-6). The slice is built and tested against a fake adapter that behaves like a platform, so each real adapter later is one class and its settings.

## Requirements
- PRD § Platform stats: one engagement formula, a "last updated" time on every stat, a warning past 7 days, tokens deleted on disconnect. See `../../_shared/product/prd.md`.
- FR-06 the latest snapshot with its date on the profile; FR-07 Verified when an account synced in the last 7 days; FR-15 and FR-16 search by platform, followers and engagement, unverified creators ranked below; FR-28 connect and disconnect through the platform's own sign-in; FR-29 a daily snapshot and "disconnected" on token failure. See `../../_shared/product/srs.md` § Functional requirements.
- IF-01 one adapter shape; IF-02 retry with backoff, three times at most; IF-03 only the normalised snapshot is stored; NFR-04 tokens encrypted at rest; NFR-03 RLS on every table.

## Scope
- In, as tasks from `../../_shared/plan/tasks.md` phase 14, in this order:
  1. ST-01 `social_accounts` and `stats_snapshots` with RLS; nobody but system code reads a token
  2. ST-02 tokens encrypted with a key from the environment; the dev key is refused in production
  3. ST-03 the adapter interface and the fake adapter
  4. ST-06 connect, reconnect and disconnect, shaped as the real sign-in flow: Wasla sends the creator to the platform, the platform sends them back with a code
  5. ST-04 the daily sync job; ST-05 the engagement formula and the Verified rule
  6. ST-07 the connected platforms section; ST-08 stats on the public profile
  7. ST-09 stats on search cards and the applicants table, verified creators first, and the platform, follower and engagement filters and sorts
  8. From phase 15b, the parts that need only account numbers: follower growth in the creator report, "applicants with a connected account" in the campaign funnel, and platform connections in the admin report (RP-12, RP-11 in part)
- One account per platform for a creator, and a platform account belongs to one creator only.
- The fake adapter is switched on by a setting and refused in production. Its "platform sign-in" is a dev-only page that offers a few sample accounts, one of which fails its token later. With no adapter switched on for a platform, its Connect button is not shown and the stats parts of pages stay hidden, as today; the website learns which platforms can be connected from the API, replacing the `hasCreatorStats` build switch.
- Sync: every connected account once a day; a failed read is retried up to three times with growing waits, then left for the next day; a refused token marks the account disconnected at once and tells the creator in the bell and by email. An account not synced for 7 days shows the stale warning and no longer counts towards Verified.
- Snapshots: one per account per day (followers, average views, likes and comments over the last 12 posts, engagement rate, audience country and age split where the platform gives them). Disconnecting deletes the tokens, the account and its snapshots.
- A brand's search and applicant ranking: verified first, then the chosen sort. A creator with no account still appears, marked Unverified, and is left out only when a platform, follower or engagement filter is set.
- The export of my data gains the creator's accounts and snapshots, never tokens; deleting an account removes them.
- Out: the YouTube, Instagram and TikTok adapters (THE-26, THE-27, THE-28, each blocked on its platform app); numbers per post, and with them views, cost per 1,000 views and post performance in reports (RP-08 to RP-10, the rest of RP-11); a "refresh now" button; rotating the token key.

## Changes
- Data: two migrations, the next free numbers, each table with its RLS in its own file. `social_accounts` (creator, platform, the platform's own account id, handle, status, encrypted tokens, connected at, last synced at, last failure). `stats_snapshots` (account, day, the numbers above). The creator reads and removes their own accounts; anyone who can read the creator's profile reads the account without its tokens and its snapshots; only system code writes snapshots and tokens. A verified mark kept on `creator_profiles` for search, set by system code.
- API:
  - `GET /api/v1/platforms`: which platforms can be connected.
  - `GET /api/v1/me/social-accounts`; `POST /api/v1/me/social-accounts/{platform}/connect` answers with the address to send the creator to; `GET /api/v1/social/callback/{platform}` finishes it; `POST /api/v1/me/social-accounts/{id}/reconnect`; `DELETE /api/v1/me/social-accounts/{id}`.
  - The creator profile, public profile, search cards, applicant rows and creator dashboard carry accounts, the latest snapshot, `verified` and stale flags. `GET /api/v1/creators` gains the platform, follower and engagement filters and the follower and engagement sorts.
  - The creator, campaign and admin reports gain the parts named above.
- Web: `social.*` in the data layer's API source; the connected platforms section, public profile stats, search filters and cards, applicant columns, dashboard stale warning and the report parts run in API mode with no redesign; a page that receives the creator back from the platform; the dev-only sample sign-in page.

## Tests
- RLS: no role but system reads a token column; a creator changes only their own accounts; snapshots cannot be written by a user.
- `TokenCipherTest` (NFR-04): round trip, a wrong key fails, the stored value is not the token.
- `ConnectIT` (FR-28): the whole flow with the fake adapter; a forged or reused return code refused; a second account on the same platform refused; a platform account already used by another creator refused; disconnect removes tokens and snapshots.
- `SyncJobIT` (FR-29, IF-02): with a fixed clock: a snapshot per account per day and none twice; three retries then tomorrow; a refused token disconnects and notifies; one account's failure does not stop the others.
- `EngagementTest`, `VerifiedIT` (FR-07): the formula on known posts; verified on day 7 and not on day 8; no account, a stale one and a disconnected one are unverified.
- `SearchStatsIT` (FR-15, FR-16): each new filter and sort, verified first, and the 10,000-creator timing test still under 1 second.
- Production guard: the fake adapter and the dev key refuse to start under the production profile.
- Web: mocked-fetch tests per method; by hand in API mode with the fake adapter: connect from the profile, see the numbers on the public page and in a brand's search, run the job with a failing token and see the account disconnected with its notice, reconnect, disconnect.

## Open questions
For Ridha:
1. Until the real platform apps are approved, a creator on the live site has no way to show numbers. Should a creator be able to type their own follower count per platform, shown as "self-reported" and never Verified, or should the site show no numbers until accounts can be connected?

## Built
