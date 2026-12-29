---
title: "THE-24 Platform stats: connect, daily sync and verified numbers"
description: "A creator connects a platform account, Wasla reads its numbers every day, and brands see verified stats on profiles, in search and on applicants"
status: done   # briefed -> approved -> built -> in-review -> done
linear: https://linear.app/thecreatorspace/issue/THE-24
pr: https://github.com/Ri-dha/wasla/pull/77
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
None open. Answered by Ridha on 2026-12-29:
- Until a platform can be connected the site shows no numbers for it, and no creator types their own. Every creator is Unverified until then; stats parts of pages stay hidden.

## Built
Merged into `dev` in pull request 77 (ST-01 to ST-09, RP-12, RP-11 in part), covering THE-24 and THE-25. The rules are now in `../../_shared/conventions/stats.md`.

- Migrations: `V034` social accounts, `V035` their tokens (system only), `V036` snapshots, `V037` sign-in states, `V038` the derived columns on creator profiles, the disconnect notice and the account-emptying function extended.
- As briefed, with these differences:
  - The platform returns the browser to a page of the website, which posts the code to `POST /api/v1/social/callback/{platform}` with the user's session; the brief had the platform call the API directly.
  - A creator whose only accounts are disconnected is left out of search until they reconnect, as the demo and the search page's footnote say.
  - The disconnect notice is always emailed; it has no switch in Settings.
  - A temporary failure on the very first read still connects the account, with the snapshot left to the next sync.
  - Disconnecting deletes on Wasla's side only; the adapter has no call to revoke at the platform.
  - The build switch `hasCreatorStats` is gone; `hasPostStats` hides numbers per post.
- Settings: `WASLA_TOKEN_KEY` (required; the API does not start without it), `WASLA_FAKE_PLATFORMS`, `WASLA_STATS_SYNC_CRON` (03:30 Baghdad), `WASLA_STATS_RETRY_WAITS`.
- Checked end to end against the API in Compose on 2026-12-29, the job run every minute:
  - Connect: refused for a brand and an unknown platform; a bad code, a reused state, another user's state and the wrong platform all refused; a second account on a platform and an account already taken refused.
  - Tokens: stored encrypted; the account's own creator and an admin read no token row; a creator can change neither a snapshot nor their own verified mark.
  - Seen by others: the public profile and search carry accounts and numbers and no token; each filter and sort, verified first; applicants verified first with the count of new verified ones.
  - Sync: a refused token disconnected the account with its notice and email, and the creator left search; a temporary failure was recorded and the account kept; one snapshot per account after two runs in a day.
  - Verified: still verified 7 days after the last sync, stale and unverified at 8, with the dashboard warning and the public page showing it.
  - Reconnect: another creator's account not found, a different platform account refused, the same one accepted. Disconnect and account deletion removed the account, tokens and snapshots.
  - Reports and export: platform connections and verified creators for the admin, follower history for the creator, "with a connected account" in the campaign funnel; the export lists accounts and snapshots and no token.
  - With no adapter switched on: no platform listed, connecting refused, search unchanged.
- Left open: an existing `.env` needs the `WASLA_TOKEN_KEY` line from `.env.example` or the API will not start; a real return from a platform across sites is untested until a real adapter exists; if every adapter is switched off after accounts exist, search cards still show their numbers; a campaign's follower minimum is not enforced on applying; pages were viewed by the build agent in English, Arabic and at phone width, not Kurdish; the new Arabic and Kurdish texts need a native review.
