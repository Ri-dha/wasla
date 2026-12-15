---
description: The whole build as small tasks, by phase, with the Linear issue each phase belongs to
---
# Tasks - the build in small pieces

> Approved by Ridha on 2026-12-14. Linear holds status; this file holds the breakdown and the order.
> Pages named in "Web" tasks are artboards on the design canvas: [../design/CONTEXT.md](../design/CONTEXT.md).

## Context

Ridha approved the 34 page designs on the canvas, built with daisyUI. The repo today has only email/password auth, four placeholder-styled pages and the RLS framework. Everything else in the roadmap (milestones 2 to 4) is unbuilt, and the designs added three things the PRD does not have: a document at sign-up with admin review, report pages, and per-post numbers.

This plan breaks the whole build into about 150 small tasks, each focused on one aspect (one table, one endpoint group, one page), so each can be briefed, built, tested and reviewed on its own.

## How every task runs

- **One task = one small PR into `dev`.** Branch from `dev`, named `the-<n>-<task-id>-<slug>`. After each phase, one `Release:` PR from `dev` to `main`.
- **Tracking:** each phase maps to a Linear parent issue (existing THE-n or a new one). Each task below becomes a Linear sub-issue with the task ID in its title (for example `C-03 Campaign create and edit API`).
- **Briefs:** one record per parent issue in `docs/work/THE-n-<slug>/CONTEXT.md` (template `../../_templates/issue/CONTEXT.md`), listing its tasks. Ridha approves the brief before the first task of a phase starts (stage `01_spec`).
- **Task layers, always in this order:** `DB` (migration + RLS policies + RLS test) → `API` (entity, service, controller, integration test) → `Types` (`npm run api:pull && npm run api:types`) → `Web` (page from the design, strings in `ar`, `ckb`, `en`).
- **Done for every task:** `cd api && ./mvnw verify` and `cd web && npm test && npm run lint && npx next typegen && npm run typecheck && npm run build` pass; tests name their FR/NFR id; docs link check passes if `docs/` changed.

## Decisions this plan rests on

Also recorded in [decisions.md](decisions.md).

1. **Review gate:** an account whose document is not yet approved can log in and edit its profile, but cannot publish a campaign or apply (same gate as email verification, FR-02).
2. **THE-9** closes as "framework done"; each table ships in its own feature migration (`V003` onward, next free number).
3. **Reports:** payment-based reports ship before the pilot (phase 15a); per-post numbers ship after stats (phase 15b).
4. **daisyUI replaces shadcn/ui** as the component layer. Recorded in `docs/_shared/plan/decisions.md`; the SRS tech-stack line is Ridha's to update in the live doc.
5. **Spec corrections found while planning:** pitch limit is 1,000 characters (FR-11; the design says 600); applications also have `declined` and `withdrawn` states (SRS state table).

## Reuse (already in the repo, do not rebuild)

- RLS: `api/.../common/rls/RlsJpaTransactionManager.java`, `RlsContext.asSystem(tx, …)`; SQL helpers `app.current_user_id()`, `app.is_admin()`, `app.is_system()` from `V001`; trigger pattern from `V002__guard_user_privileges.sql`.
- Entities extend `api/.../common/persistence/BaseEntity.java`. Errors use `ApiException` + `ApiExceptionHandler` (problem detail with `code`).
- `RateLimiter.check(key, limit, window)` for apply and upload endpoints (NFR-05). `CurrentUser.id()` for the signed-in user. `AccountMailer` interface for all email.
- Tests extend `api/src/test/java/iq/wasla/IntegrationTest.java`; RLS tests follow `RowLevelSecurityIT`.
- Web: typed client `web/src/lib/api/client.ts`, `useAuth()` in `web/src/lib/auth/AuthProvider.tsx`, `useI18n()` (`t`, `tError`), `formatIqd` in `web/src/lib/money.ts`, locale routing in `web/src/proxy.ts`.
- Design source for every Web task: the canvas artboard named in the task; theme values in the canvas's `wasla.css` asset.

---

## Phase 0: Housekeeping and tracking (no Linear parent; chore PRs)

| ID | Task | Done when |
|---|---|---|
| H-01 | Commit the daisyUI skill files (`.agents/`, `.claude/skills/`, `skills-lock.json`) | Merged to `dev` |
| H-02 | Add `docs/_shared/design/CONTEXT.md`: canvas link, page-to-artboard list, theme tokens | Link check passes |
| H-03 | Update `decisions.md` (daisyUI, review gate, THE-9, reports timing) and `roadmap.md` (new issues) | Link check passes |
| H-04 | Add this task list (this file); add the sub-issue rule to `docs/stages/01_spec/CONTEXT.md` | Link check passes |
| H-05 | Fix the stale THE-10 record (`status`, PR link) and regenerate `docs/work/_index.md` | Index matches Linear |
| H-06 | Linear: create parent issues (UI foundation, Sign-up documents and review, Settings, Reports) and sub-issues for phases 1 to 3; close THE-9 with a note | Issues exist with task IDs |
| H-07 | Give Ridha the list of PRD/SRS additions (documents, review state, reports, per-post stats, daisyUI) for the live docs | List delivered |

## Demo phase: every page on dummy data (added 2026-12-14, done)

Ridha asked to see a clickable demo first, so the "Web" tasks of the later phases were built early
against a demo data layer. What remains in each later phase is its `DB`, `API` and `Types` tasks,
plus implementing that feature's methods in `web/src/lib/data/apiSource.ts`. See
[web-pages](../conventions/web-pages.md).

| ID | Task | Done when |
|---|---|---|
| D-01 | Typed data layer, dummy data matching the designs, generated sample files, demo sign-in | Merged (PR 14) |
| D-02 | Route scaffold, role dispatch, page stubs, per-area dictionaries | Merged (PR 15) |
| D-03 | Pages: shell, admin and reports, deals, brand, creator | Merged (PRs 16, 18, 19, 20, 21) |
| D-04 | Shared polish: formatting, navigation, data-layer gaps, hydration warning | Merged |

Web tasks this covered, to be re-checked against the real API when their backend lands: U-07 to
U-09, A-03, R-09 to R-11, P-04, P-09, P-10, P-12, C-06, C-07, AP-06 to AP-08, AP-11, AP-13, S-04 to
S-06, D-09 to D-12, DL-05, PY-05, PY-06, M-04, N-05 to N-09, AD-02, AD-05, ST-07, ST-08, RP-03 to
RP-06, RP-10.

## Phase 1: UI foundation (THE-36)

| ID | Task | Canvas / files | Done when |
|---|---|---|---|
| U-01 | Install `daisyui`, add `@plugin "daisyui"` and the Wasla theme to `web/src/app/globals.css`; remove the shadcn-style tokens | theme from `wasla.css` | Build passes; a `btn btn-primary` renders teal |
| U-02 | Replace `web/src/components/ui/{button,card,input,label}.tsx` with daisyUI classes; delete unused `class-variance-authority` usage | — | No imports of removed files |
| U-03 | Layout primitives: page container, page header, split layout, stat row, empty state | — | Used by U-05 |
| U-04 | Shared pieces: status badge map (one place for every state → colour + label key), initials avatar, money text, data table wrapper, pagination | — | Unit-tested badge map |
| U-05 | Role-aware top navigation with language switcher, bell, account link (replaces `SiteHeader.tsx`) | any app artboard | Brand, creator, admin, public variants render |
| U-06 | Footer and route guard helper (redirect signed-out users; redirect wrong role) | — | Guard used by dashboard |
| U-07 | Landing page | `Main` | Matches design in `en`, `ar`, `ckb` |
| U-08 | Restyle Sign up (without documents yet) and Log in, with error states | `Signup`, `Login` | Existing auth flow still passes by hand |
| U-09 | Restyle Verify email (three states) | `VerifyEmail` | Three states reachable |
| U-10 | RTL pass: logical utilities only, Arabic and Kurdish fonts, `dir` per locale | `ArSignup` | No `left`/`right` utilities in `web/src` |
| U-11 | Add Playwright with one smoke test per locale (landing loads, sign-up form submits) and run it in CI | `.github/workflows/ci.yml` | CI job green |

## Phase 2: Finish auth (THE-10)

| ID | Task | Layer | Done when |
|---|---|---|---|
| A-01 | `password_reset_tokens` table with system-only RLS | DB | RLS test: app role without system flag sees none |
| A-02 | Request-reset and set-new-password endpoints; revoke all refresh tokens on reset; rate limited; same answer for unknown email | API | `AuthFlowIT` cases pass |
| A-03 | Reset password page (two steps) | Web · `ForgotPassword` | Flow works against dev API |
| A-04 | Resend mail sender behind `AccountMailer`, active in `prod` when `WASLA_RESEND_API_KEY` is set; replaces `UnsentAccountMailer` | API | Unit test with a fake HTTP server |
| A-05 | Localised email templates: verify email, reset password (`messages_{ar,ckb,en}.properties`) | API | Rendered in three languages in a test |
| A-06 | Lock the refresh-token row during rotation (`select … for update`) so two concurrent refreshes cannot both succeed | API | Concurrent IT: exactly one succeeds |
| A-07 | Trusted client address for rate limits: read forwarded headers only from the proxy; document in `auth.md` | API | IT with spoofed `X-Forwarded-For` is still limited |
| A-08 | `AuditLog` writer service (who, entity, from, to) used by every later state change | API | Unit test; first use in R-05 |
| A-09 | Server error messages by code in `messages_*.properties`; `ApiException` carries a code only | API | Problem detail text follows `Accept-Language` |
| A-10 | Google sign-in (blocked on THE-5): OAuth login, link to existing email, role chosen on first login | API + Web | IT with a mocked provider |

## Phase 3: Files, sign-up documents and account review (THE-37)

| ID | Task | Layer | Done when |
|---|---|---|---|
| R-01 | `common/storage`: S3 client for SeaweedFS, config properties, bucket bootstrap in dev | API | IT against a SeaweedFS Testcontainer |
| R-02 | `files` table (owner, purpose, object key, content type, size) with RLS: owner and admin read; system write | DB | RLS test |
| R-03 | Upload endpoint: type allow-list (PDF, JPG, PNG), size limit 10 MB, rate limited; private download through the API only | API | IT: oversize and wrong type rejected; other user gets 404 |
| R-04 | `users.review_status` (`pending`, `approved`, `rejected`) + `account_documents` (user, kind: `TRADE_LICENCE` or `NATIONAL_ID`, file, decision, note); extend the V002 trigger so users cannot change their own review status | DB | RLS + trigger tests |
| R-05 | Sign-up accepts the document; brands need a trade licence, creators an ID; `GET /me` returns `reviewStatus` | API | `AuthFlowIT`: sign-up without document is rejected |
| R-06 | Review gate helper `requireApprovedAndVerified()` for publish and apply (used in C-04, AP-02) | API | Unit test |
| R-07 | Admin API: list users with filters, view document, approve, reject with note, suspend, lift suspension (FR-04); each writes audit | API | IT: non-admin gets 403; suspended user cannot log in or refresh |
| R-08 | Admin bootstrap: a `prod`-safe command or env-seeded first admin | API | IT creates an admin from config once |
| R-09 | Sign-up page: role-dependent document field and "In review" notice | Web · `Signup`, `ArSignup` | Upload works; errors translated |
| R-10 | "In review" and "Rejected, upload again" banners on the dashboards | Web | Both states shown |
| R-11 | Admin users page | Web · `AdminUsers` | Approve and suspend work end to end |
| R-12 | Emails: document approved, document rejected | API | Template test in three languages |

## Phase 4: Profiles (THE-13)

| ID | Task | Layer | Done when |
|---|---|---|---|
| P-01 | Reference data: niches, industries, Iraqi cities, languages (seed migration, read-only endpoint, translated names) | DB + API | Lists returned per locale |
| P-02 | `brand_profiles` table + RLS (read all; write own) | DB | RLS test |
| P-03 | Brand profile API: get own, update, logo upload (via R-03) | API | IT |
| P-04 | Brand profile page | Web · `BrandProfile` | Save and reload shows values |
| P-05 | `creator_profiles` table + RLS (read all active; write own); 1 to 3 niches enforced (FR-05) | DB | RLS + constraint tests |
| P-06 | Creator profile API: get own, update, photo upload | API | IT |
| P-07 | `rate_cards` table + RLS | DB | RLS test |
| P-08 | Rate card API: list, add, update, remove; whole dinars only | API | IT |
| P-09 | Edit creator profile page: about, niches, languages | Web · `CreatorProfileEdit` (top) | Works |
| P-10 | Rate card editor section | Web · `CreatorProfileEdit` (rate card) | Works |
| P-11 | Public creator profile read API by handle; link on/off toggle (A6) | API | IT: hidden profile returns 404 to anonymous |
| P-12 | Public creator profile page, stats area shows "Not connected" placeholders | Web · `CreatorProfile` | Works signed out and signed in |
| P-13 | Profile completeness value for the creator dashboard | API | Unit test |

## Phase 5: Campaigns (THE-14)

| ID | Task | Layer | Done when |
|---|---|---|---|
| C-01 | `campaigns` table (PRD C1 fields, budget as bigint IQD) + RLS: brands read open + own, write own; creators read open | DB | RLS test per rule |
| C-02 | State machine draft → open → closed → completed (FR-09), with audit rows | API | Unit test of every allowed and blocked move |
| C-03 | Create, edit, delete-draft API with validation | API | IT |
| C-04 | Publish endpoint behind the review gate (R-06, FR-02) | API | IT: unverified or unapproved gets 403 with code |
| C-05 | Brand campaign list API with state filter and counts | API | IT |
| C-06 | Campaigns list page with state tabs | Web · `BrandCampaigns` | Works |
| C-07 | Create/edit campaign form, save draft and publish | Web · `CampaignEdit` | Draft → publish works |
| C-08 | Daily job: close campaigns past the application deadline (ShedLock) | API | IT with a fixed clock |
| C-09 | Complete a campaign when all its deals are completed or cancelled | API | IT (after D-phase; stub until then) |

## Phase 6: Applications and invitations (THE-15, THE-16, invite part of THE-17)

| ID | Task | Layer | Done when |
|---|---|---|---|
| AP-01 | `applications` table (states: invited, applied, shortlisted, accepted, rejected, declined, withdrawn), unique per campaign + creator; RLS per SRS table | DB | RLS test |
| AP-02 | Open-campaign browse API: filter by platform, niche, budget, country; sort; pagination (FR-10) | API | IT |
| AP-03 | Campaign detail API for creators (brand summary, own application if any) | API | IT |
| AP-04 | Apply API: once per campaign, pitch ≤ 1,000 chars, price in IQD, blocked after deadline or when not open, review gate, rate limited (FR-11, FR-12, NFR-05) | API | IT for each rule |
| AP-05 | Withdraw own application | API | IT |
| AP-06 | Browse campaigns page with filters | Web · `CampaignBrowse` | Works |
| AP-07 | Campaign detail and apply form | Web · `CampaignDetail` | Works |
| AP-08 | My applications page with tabs and withdraw | Web · `Applications` | Works |
| AP-09 | Applicants API for the brand: list with creator summary, verified first, filters and sort | API | IT: other brand gets nothing |
| AP-10 | Shortlist, accept, reject API (FR-13); emits events for notifications (N-phase) | API | IT of state moves |
| AP-11 | Campaign and applicants page: tabs, table, pitch panel, decisions | Web · `CampaignApplicants` | Works |
| AP-12 | Invite API: brand invites a creator to an open campaign; creator accepts or declines (FR-14) | API | IT |
| AP-13 | Invitation card on Applications and invited state on campaign cards | Web · `Applications`, `CampaignBrowse` | Works |

## Phase 7: Creator search (THE-17)

| ID | Task | Layer | Done when |
|---|---|---|---|
| S-01 | Search query API: niche, country, language, price now; platform, followers, engagement once stats exist; excludes suspended (FR-15, FR-16); sort; pagination | API | IT per filter |
| S-02 | Indexes + seed script for 10,000 creators and a timing test under 1 s (NFR-02) | DB + test | Timing test passes |
| S-03 | `saved_creators` table + RLS + save/unsave API (S3) | DB + API | RLS test, IT |
| S-04 | Find creators page: filter panel, result cards, sort, pagination | Web · `CreatorSearch` | Works |
| S-05 | Invite-to-campaign dialog (choose one of the brand's open campaigns) | Web | Works from search and public profile |
| S-06 | Saved shortlist view | Web | Works |

## Phase 8: Deals and terms (THE-18)

| ID | Task | Layer | Done when |
|---|---|---|---|
| D-01 | `deals` table + RLS (party-only, admin all) | DB | RLS test: third brand and creator see nothing |
| D-02 | `contract_terms` table: version, deliverables list, price, revisions, usage rights, payment schedule, accepted-by timestamps; locked rows cannot be updated (trigger) | DB | RLS + trigger tests |
| D-03 | Create a deal with draft terms when an application or invite is accepted (FR-17) | API | IT |
| D-04 | Deal state machine (negotiating, active, in_review, completed, cancelled, disputed) with audit | API | Unit test of all moves |
| D-05 | Edit draft terms: new version, clears the other side's acceptance (FR-18) | API | IT |
| D-06 | Accept terms: when both accept, lock the version, set active, create deliverables and payments (FR-19) | API | IT |
| D-07 | Cancel during negotiation; raise dispute (FR-24) | API | IT |
| D-08 | Deals list API (role-aware columns, state filter, next step) | API | IT |
| D-09 | Deals list page | Web · `Deals` | Works for brand and creator |
| D-10 | Deal header + tab shell shared by the three deal pages | Web | Used by D-11, DL-05, M-04 |
| D-11 | Terms page: editable draft, changed-field highlights, accept, who-accepted panel | Web · `DealTerms` | Two users reach "active" by hand |
| D-12 | Version history panel | Web · `DealTerms` (side) | Shows each version and its changes |

## Phase 9: Deliverables (THE-19)

| ID | Task | Layer | Done when |
|---|---|---|---|
| DL-01 | `deliverables` table + RLS | DB | RLS test |
| DL-02 | Submit API: post URL (validated per platform) + optional screenshot; deal → in_review (FR-20) | API | IT |
| DL-03 | Approve / request changes with note; blocked beyond the agreed revision count (FR-21) | API | IT |
| DL-04 | Deal completes when all deliverables approved and all payments confirmed (FR-22) | API | IT (with PY-phase) |
| DL-05 | Deliverables column: progress steps, review card (brand), submit form (creator) | Web · `DealWork` (left) | Works for both roles |

## Phase 10: Payments (THE-20)

| ID | Task | Layer | Done when |
|---|---|---|---|
| PY-01 | `payments` table + RLS | DB | RLS test |
| PY-02 | Mark paid (brand only, optional reference + receipt file); confirm (creator only) (FR-26); audit | API | IT: wrong role gets 403 |
| PY-03 | Daily overdue job with ShedLock; notifies both sides (FR-27) | API | IT with fixed clock |
| PY-04 | Payments list + totals API (owed, paid, marked paid, overdue), role-aware | API | IT |
| PY-05 | Payments panel on the deal page | Web · `DealWork` (right) | Works |
| PY-06 | Payments page with state tabs | Web · `Payments` | Works for both roles |
| PY-07 | CSV export of payments | API + Web | File downloads with correct rows |

## Phase 11: Messages (THE-21)

| ID | Task | Layer | Done when |
|---|---|---|---|
| M-01 | `messages` table + RLS | DB | RLS test |
| M-02 | Send and list API with attachments up to 10 MB (FR-23), pagination | API | IT |
| M-03 | System lines in the thread for terms, deliverable and payment events | API | IT |
| M-04 | Messages page: thread, composer, attachments | Web · `DealMessages` | Works |
| M-05 | Refresh on focus and a short poll; unread count on the Deals nav item | Web | New message appears without reload |

## Phase 12: Notifications, dashboards and settings (THE-22, THE-38)

| ID | Task | Layer | Done when |
|---|---|---|---|
| N-01 | `notifications` table + RLS (own only) | DB | RLS test |
| N-02 | Domain events → notification rows for every PRD N1 event | API | IT per event |
| N-03 | `notification_prefs` + email sending per event, three languages (FR-30) | DB + API | IT: turned-off event sends no email |
| N-04 | List, unread count, mark read APIs | API | IT |
| N-05 | Notifications page and bell badge | Web · `Notifications` | Works |
| N-06 | Brand dashboard: stats and "needs your attention" | API + Web · `BrandDashboard` | Works |
| N-07 | Creator dashboard: stats, attention list, new campaigns in your niches | API + Web · `CreatorDashboard` | Works |
| N-08 | Settings: language (saved to user), change email (re-verify), change password | API + Web · `Settings` | Works |
| N-09 | Settings: email-notice toggles | Web · `Settings` | Works |
| N-10 | Export my data (NFR-06) | API + Web | JSON download contains the user's rows only |
| N-11 | Delete account: blocked with active deals; removes profile, tokens, snapshots; deals kept anonymised | API + Web | IT of each rule |

## Phase 13: Admin (THE-23)

| ID | Task | Layer | Done when |
|---|---|---|---|
| AD-01 | Admin overview counts API (users, campaigns, deals by state, disputes) | API | IT |
| AD-02 | Admin overview page | Web · `AdminOverview` | Works |
| AD-03 | Admin deals list + deal detail API (any deal, read-only) | API | IT |
| AD-04 | Settle dispute: outcome + note, notifies both sides, audit | API | IT |
| AD-05 | Admin deals and disputes page | Web · `AdminDeals` | Works |
| AD-06 | Admin can close any campaign (FR-09) | API + Web | IT |
| AD-07 | Audit log viewer for one entity | API + Web | Shows who, from, to, when |

## Phase 14: Platform stats (THE-24 to THE-28; connections blocked on THE-4, 5, 6)

| ID | Task | Layer | Done when |
|---|---|---|---|
| ST-01 | `social_accounts` (encrypted tokens, status) + `stats_snapshots` tables; RLS hides tokens from everyone but system | DB | RLS test: tokens unreadable |
| ST-02 | Token encryption with a server-held key (NFR-04) | API | Unit test round trip; key from env |
| ST-03 | Adapter interface with one output shape (IF-01) + a fake adapter for tests and dev | API | Fake adapter drives all later tests |
| ST-04 | Daily sync job: snapshot per account, retry with backoff ≤ 3 (IF-02), mark disconnected on token failure (FR-29), ShedLock | API | IT with the fake adapter |
| ST-05 | Engagement-rate formula (PRD) and Verified rule: synced in the last 7 days (FR-07) | API | Unit tests |
| ST-06 | Connect, reconnect, disconnect API (deletes tokens) (FR-28) | API | IT |
| ST-07 | Connected platforms section | Web · `CreatorProfileEdit` (platforms) | Works with the fake adapter |
| ST-08 | Stats on the public profile: tiles, audience bars, last-updated, stale warning | Web · `CreatorProfile` | Works |
| ST-09 | Stats in applicants table and search cards; verified-first ranking; platform, follower and engagement filters in search | API + Web | IT + pages updated |
| ST-10 | YouTube adapter (EI-02, EI-03) | API | Contract test with recorded responses |
| ST-11 | Instagram adapter (EI-01) | API | Contract test |
| ST-12 | TikTok adapter (EI-04), no demographics | API | Contract test |

## Phase 15: Reports (THE-39)

**15a, before the pilot (payment and deal data only)**

| ID | Task | Layer | Done when |
|---|---|---|---|
| RP-01 | Brand report API: spend by month, deals, by campaign, by creator (no views yet) | API | IT against seeded deals |
| RP-02 | Creator report API: earnings by month, by brand, on-time delivery, days to be paid | API | IT |
| RP-03 | Chart components: bar chart, line chart, labelled progress rows, each with a table fallback | Web | Rendered in RTL too |
| RP-04 | Brand reports page | Web · `BrandReports` | Works; view columns show "Not available" |
| RP-05 | Creator reports page (earnings parts) | Web · `CreatorReports` | Works |
| RP-06 | Admin report API + page: pilot gate, new accounts, campaign-to-deal counts, document reviews, by niche | API + Web · `AdminReports` | Works |
| RP-07 | CSV and PDF export for the three reports | API + Web | Files download |

**15b, after stats**

| ID | Task | Layer | Done when |
|---|---|---|---|
| RP-08 | `post_stats` table + per-post fetch in each adapter for approved deliverables | DB + API | IT with the fake adapter |
| RP-09 | Views, engagement and cost per 1,000 views in the brand report | API + Web | Columns filled |
| RP-10 | Campaign report page | API + Web · `CampaignReport` | Works |
| RP-11 | Follower growth and sponsored-post performance in the creator report | API + Web | Works |
| RP-12 | Platform connection health in the admin report | API + Web | Works |

## Phase 16: Quality, operations and launch (THE-11, THE-12, THE-29, THE-30, THE-34)

| ID | Task | Done when |
|---|---|---|
| Q-01 | Playwright journey: brand and creator from sign-up to a completed, paid deal, in all three languages (NFR-10) | Green in CI |
| Q-02 | axe checks and keyboard pass on every page (NFR-09); 360 px layout check | No serious violations |
| Q-03 | Lighthouse in CI on landing, browse, deal page (NFR-01) | LCP under 2.5 s |
| Q-04 | Native review of all Arabic and Kurdish strings (needs a reviewer from Ridha) | Reviewed strings merged |
| Q-05 | CI builds Docker images on merge to `main` (rest of THE-12) | Images published |
| Q-06 | API health check in `compose.yaml`; `web` waits for a healthy API | `docker compose --profile app up` starts cleanly |
| Q-07 | Monitoring stack: VictoriaMetrics, vmalert rules, Alertmanager to Telegram, Grafana, Uptime Kuma (THE-11) | Test alert reaches Telegram |
| Q-08 | Logging stack: Filebeat, Elasticsearch, Kibana profile (THE-11) | API lines visible in Kibana |
| Q-09 | Nightly backup to SeaweedFS, 7 days kept, restore test (NFR-08) | Restore test documented |
| Q-10 | Production server, reverse proxy with TLS, deploy steps (THE-29) | Site reachable over HTTPS |
| Q-11 | Legal pages with the lawyer's text (THE-34) | `Legal` shows real text |
| Q-12 | Security review checklist: RLS on every table, rate limits, upload handling, secrets (THE-30) | Checklist signed off |

---

## Order and dependencies

```
0 → 1 → 2 → 3 → 4 → 5 → 6 → 7 → 8 → 9 → 10 → 11 → 12 → 13 → 15a → pilot-ready
                                                    14 (starts when THE-4/5/6 clear; ST-01..09 can start any time after phase 4 using the fake adapter) → 15b
16 runs alongside: Q-05, Q-06 early; Q-07..Q-10 before the pilot; Q-01..Q-03 grow with each phase
```

- Blocked on Ridha: THE-4, 5, 6 (platform apps; A-10 and ST-10..12), THE-34 (Q-11), a native reviewer (Q-04), brief approval at the start of each phase.
- Start: phase 0 (H-01 to H-07), then the phase 1 brief.

## Verification

- **Per task:** the two check commands in "How every task runs"; each `DB` task adds an RLS test proving another user cannot read or change the rows; each `API` task adds an integration test naming its FR id.
- **Per phase:** click through the phase's pages against `docker compose up` + `./mvnw spring-boot:run` + `npm run dev` as a brand and a creator, in English and Arabic, comparing with the canvas artboards; then the `Release:` PR to `main` with CI green.
- **Whole product:** Q-01's Playwright journey (sign-up → campaign → apply → accept → terms → deliverable → payment → completed) passing in `ar`, `ckb` and `en`.
