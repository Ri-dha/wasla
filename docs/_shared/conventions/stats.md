---
description: How a platform account is connected, synced and shown, and what Verified means
---
# Platform stats

- Each platform sits behind one `PlatformAdapter` (IF-01): the address to send the creator to, a
  code exchanged for tokens and the platform's own account id, a token refresh, and one normalised
  read. A failure is either "token refused" or "temporary". A real platform is one adapter class
  and its settings; nothing else changes.
- A platform with no adapter cannot be connected. `GET /api/v1/platforms` lists the ones that can;
  the website reads it at run time and hides the connect section and every account-level stat
  when the list is empty; report pages show numbers per post by the same list.
- The fake adapter is for development and tests only: on through `WASLA_FAKE_PLATFORMS`, refused
  under the production profile. Its sign-in is the dev-only page `/dev/platform-sign-in`; a sample
  account named `revoked…` loses its token at the next sync and `flaky…` fails temporarily.
- Connecting: the API answers with the platform's address and keeps only the hash of a single-use
  state, bound to the user and platform, for 10 minutes. The platform returns the browser to the
  website (`/social/callback/{platform}`), which posts the code and state to the API with the
  user's own session. One account per platform for a creator; a platform account belongs to one
  creator; a reconnect must come back as the same account.
- Tokens live in `social_account_tokens`, which only system code reads or writes, encrypted with
  AES-GCM under `WASLA_TOKEN_KEY` (NFR-04). The API does not start without the key, and the
  production profile refuses the dev key. No view, export or log carries a token or the
  platform's own account id.
- The sync job runs once a day, each account in its own transaction: up to three reads with the
  waits in `WASLA_STATS_RETRY_WAITS`, then tomorrow; a refused token disconnects the account at
  once and tells the creator (kind `platform_disconnected`, always emailed). One snapshot per
  account per Baghdad day. Suspended and deleted creators are skipped.
- Engagement rate is likes plus comments over the last 12 posts, per post, over followers.
- Verified (FR-07): at least one connected account synced within 7 Baghdad days; day 8 is stale.
  `creator_profiles.verified`, `top_followers`, `top_engagement` and `accounts_lost` are derived
  by system code on connect, sync and disconnect and reconciled by the daily job; the app role
  cannot change them.
- Search and the applicants list put verified creators first, then the chosen sort. A creator
  with no account appears as Unverified unless a platform, follower or engagement filter is set;
  one whose only accounts are disconnected is left out of search until they reconnect.
- Disconnecting, and deleting the creator's account, removes the account, its tokens and its
  snapshots.
- Numbers per post (`post_stats`, keyed to the deliverable, never to the account): read once
  after the brand's approval commits, on a small executor so approving never waits for a
  platform, then by the daily job for `WASLA_POST_STATS_DAYS` (30) after the post went up. One
  row per post per Baghdad day while reading; the latest row is the post's numbers. A post never
  read holds one reason row instead: `no_account`, `disconnected` or `not_found`.
- Post numbers outlive the account: disconnecting or deleting the creator's account keeps them
  and stops reading. They are read by the deal's two sides and admins, written by system code.
- In reports a post without numbers counts in no total; views of a row are null, not 0, when none
  of its posts has numbers. Engagement is likes plus comments over views; cost per 1,000 views is
  confirmed spend over views.

Source: `api/src/main/java/iq/wasla/stats/`, `V034` to `V039`,
`web/src/lib/data/api/social.ts`, `web/src/lib/data/platforms.ts`.
