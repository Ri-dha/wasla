---
type: spec-snapshot
source: https://claude.ai/artifact/LwAVEZi2pkcpNYSd23kXod
snapshot: 2026-12-14 (doc rev 30)
---

# Wasla: Software Requirements Specification (SRS)

> Snapshot, not the source. The live doc is the link in `source:` above; if they disagree, the live doc wins. Refresh with the steps in [../../stages/01_spec/CONTEXT.md](../../stages/01_spec/CONTEXT.md).

Dec 10, 2026 · @Ridha

## Introduction

This SRS turns the product requirements into testable system requirements for version 1 of Wasla, the brand and creator marketplace web app. Business goals are in the [Wasla BRD](https://claude.ai/artifact/ErBgAnkg6CJe8Y7swrZv3v); features and user journeys are in the [Wasla PRD](https://claude.ai/artifact/NSns4SpucNztA69SWeVuCu).

- **Scope:** accounts and profiles, campaigns and applications, creator search, deals (terms, deliverables, messages), payment status tracking, platform stats sync, notifications, admin.
- **Out of scope:** moving money, native mobile apps, searching creators who have not joined.
- **Conventions:** "SHALL" marks a required behaviour. Requirement IDs (FR-xx, NFR-xx) are used in code reviews and tests.
- **Terms:** a *deal* is one agreement between one brand and one creator; a *deliverable* is one piece of content in a deal; a *snapshot* is one day's stats for one connected account.

## System overview

All traffic enters through one reverse proxy; the Spring Boot API is the only component that touches the database, object storage and outside platforms.

_(Diagram in the live doc: system architecture · app, data, monitoring.)_

Everything in the picture runs as containers in one Docker Compose project. Grafana reads both VictoriaMetrics and Elasticsearch; Uptime Kuma checks the site, the API, certificates and the nightly backup from outside the app.

## Tech stack

The system is a Java 25 Spring Boot 4.1 REST API on PostgreSQL 16, with a Next.js frontend, all self-hosted in Docker Compose with a full metrics, alerting and logging stack. Spring Boot 4.1 supports Java 17 to 27 ([system requirements](https://docs.spring.io/spring-boot/4.1/system-requirements.html)).

**Application**

| Concern | Choice | Notes |
| --- | --- | --- |
| Language and framework | Java 25, Spring Boot 4.1 | Modular monolith, one package per domain (accounts, profiles, campaigns, deals, payments, stats, notifications, admin) |
| Build | Maven with wrapper (`./mvnw`) | No local Maven install needed |
| Database | PostgreSQL 16 with row-level security for tenancy | Each brand and creator only sees their own rows; the API sets the current user on every transaction |
| Migrations | Flyway, numbered from `V001` | Schema, RLS policies and seed data in versioned SQL |
| Data access | Spring Data JPA | Custom queries for creator search |
| Auth | Spring Security: email and password, Google sign-in, JWT access token + refresh cookie | Role and ownership checks on top of RLS |
| Platform connections | Spring Security OAuth2 Client | Instagram, YouTube, TikTok |
| Scheduled jobs | Spring `@Scheduled` with ShedLock | Daily stats sync, overdue payments, nightly backup |
| Object storage | SeaweedFS through the S3 API | Logos, avatars, deliverable screenshots, message attachments, database backups |
| API docs | springdoc-openapi | Frontend client generated from the spec |
| Testing | JUnit 5, Mockito, Testcontainers (Postgres 16) | RLS policies tested against a real database |
| Frontend | Next.js (React, TypeScript), Tailwind CSS, shadcn/ui | Calls the API; right-to-left ready |

**Monitoring and alerting**

| Component | Job |
| --- | --- |
| Metrics | Spring Boot Actuator + Micrometer, scraped into VictoriaMetrics |
| vmalert | Evaluates the rules in `infra/monitoring/vmalert/rules.yml` |
| Alertmanager | Sends alerts to Telegram when a bot token and chat id are set |
| Grafana | Shows metrics, the Elasticsearch logs and alerts |
| Uptime Kuma | Checks the site and API are up, certificates are valid, and the nightly backup reported in |

**Logging**

- **Format:** the API writes one JSON object per line (Logback), in Logstash shape.
- **Fields on every line:** `correlationId`, `traceId`, `spanId`, `userId`, `httpMethod`, `httpPath`.
- **Access lines:** one per request. Errors, client errors and requests over 1 second log at INFO; everything else at DEBUG.
- **By environment:** readable console plus a JSON file (`api/logs/`) in dev, JSON to stdout in production, plain text in tests.
- **Shipping:** Filebeat sends API lines to `wasla-logs-*` in Elasticsearch and other containers' output to `containers-logs-*`.
- **Viewing:** Kibana, started only on its own `kibana` Compose profile, with a prebuilt "Wasla overview" dashboard (requests per status, latency, slowest paths, errors by logger).
- **Retention:** API logs 14 days, container logs 7 days; Docker caps each container's output at 30 MB.

## Functional requirements

Each requirement maps to a PRD feature ID in brackets and must have at least one test.

**Accounts and access**

- **FR-01** The system SHALL let a visitor sign up with email and password or Google, choosing the role Brand or Creator. \[A1\]
- **FR-02** The system SHALL require email verification before a user can publish a campaign or apply. \[A2\]
- **FR-03** The system SHALL restrict every page and API call by role; a brand SHALL NOT read another brand's campaigns in draft, applications or deals.
- **FR-04** The system SHALL let an admin suspend a user; a suspended user SHALL NOT sign in. \[AD1\]

**Profiles**

- **FR-05** A creator profile SHALL hold display name, photo, bio, 1 to 3 niches, country, city, languages and a rate card per platform and format. \[A4\]
- **FR-06** A creator profile SHALL show each connected platform's latest snapshot with its date. \[A5\]
- **FR-07** The system SHALL mark a creator "Verified" when at least one platform account is connected and synced in the last 7 days.

**Campaigns and applications**

- **FR-08** A brand SHALL create a campaign with the fields in PRD C1 and save it as a draft or publish it. \[C1\]
- **FR-09** Campaign state SHALL move only draft → open → closed → completed; an admin can close any campaign. \[C2\]
- **FR-10** Creators SHALL filter open campaigns by platform, niche, budget and country. \[C3\]
- **FR-11** A creator SHALL apply once per campaign with a pitch (up to 1,000 characters) and a proposed price in IQD; creators with no connected account MAY apply and SHALL be shown as Unverified to the brand. \[C4\]
- **FR-12** The system SHALL block applications after the application deadline or when the campaign is not open.
- **FR-13** A brand SHALL shortlist, accept or reject an application; the creator SHALL be notified of each change. \[C5, N1\]
- **FR-14** A brand SHALL invite a creator to an open campaign; the creator can accept or decline. \[C6\]

**Creator search**

- **FR-15** Brands SHALL search creators by platform, follower range, engagement rate, niche, country, language and price, and sort by followers, engagement rate or newest. \[S1, S2\]
- **FR-16** Search results SHALL exclude suspended creators; creators without fresh stats SHALL appear marked Unverified and ranked below verified creators.

**Deals**

- **FR-17** Accepting an application or invite SHALL create a deal in state *negotiating* with draft terms copied from the campaign and the creator's price. \[D1\]
- **FR-18** Either party SHALL edit draft terms; any edit SHALL clear the other party's acceptance. \[D2\]
- **FR-19** When both parties accept, the system SHALL lock the terms as a numbered version, set the deal to *active*, and create its deliverables and payment entries. \[D2\]
- **FR-20** A creator SHALL submit a deliverable with a post URL and optional screenshot; the deal moves to *in review*. \[D3\]
- **FR-21** A brand SHALL approve a deliverable or request changes with a note; change requests beyond the agreed revision count SHALL be blocked. \[D4\]
- **FR-22** A deal SHALL become *completed* when all deliverables are approved and all payments are confirmed. \[D5\]
- **FR-23** Each deal SHALL have a message thread with attachments up to 10 MB each. \[D6\]
- **FR-24** Either party SHALL raise a dispute, setting the deal to *disputed* and notifying the admin. \[D7\]

**Payment tracking**

- **FR-25** Each payment entry SHALL hold amount, currency, due date and state: pending, marked paid, confirmed, overdue. \[P1, P3\]
- **FR-26** Only the brand SHALL mark a payment paid; only the creator SHALL confirm it. \[P2, P3\]
- **FR-27** A daily job SHALL set unpaid entries past their due date to *overdue* and notify both parties. \[P4\]

**Stats sync and notifications**

- **FR-28** A creator SHALL connect and disconnect Instagram, YouTube and TikTok accounts through each platform's OAuth flow.
- **FR-29** A daily job SHALL fetch a new snapshot for every connected account and mark the account *disconnected* on token failure.
- **FR-30** The system SHALL send an in-app and email notice for each event listed in PRD N1; users can turn off emails per event type. \[N1\]

## Data requirements

The schema follows the PRD data model: the 14 PRD tables plus an audit log, every one with `id` (UUID), `created_at` and `updated_at`. Access is enforced in the database with PostgreSQL row-level security, and again in the API's service layer; each rule below has an integration test.

**Access rules**

| Table | Brand can | Creator can | Admin can |
| --- | --- | --- | --- |
| creator\_profiles, social\_accounts (no tokens), stats\_snapshots, rate\_cards | Read all active | Read all; write own | All |
| social\_accounts tokens | None | None (server only) | None (server only) |
| brand\_profiles | Read all; write own | Read all | All |
| campaigns | Read open + own; write own | Read open | All |
| applications | Read and update on own campaigns | Read and create own | All |
| deals, contract\_terms, deliverables, payments, messages | Read and write where party | Read and write where party | All |
| notifications | Own | Own | All |

**State fields**

| Entity | States |
| --- | --- |
| campaigns.state | draft, open, closed, completed |
| applications.state | invited, applied, shortlisted, accepted, rejected, declined, withdrawn |
| deals.state | negotiating, active, in\_review, completed, cancelled, disputed |
| deliverables.state | todo, submitted, changes\_requested, approved |
| payments.state | pending, marked\_paid, confirmed, overdue |
| social\_accounts.status | connected, disconnected |

**Rules**

- Money is stored as whole Iraqi dinars in a bigint, with a currency column fixed to IQD in v1 so other currencies can be added later.
- Platform access and refresh tokens are encrypted with a server-held key before storage.
- Locked contract terms are never updated; a change creates a new version row.
- Every state change on deals, deliverables and payments writes an audit row: who, from, to, when.
- Deleting an account removes profile, tokens and snapshots; deal records are kept anonymised for the other party.

## External interfaces

All platform calls run on the server; the browser never sees a platform token.

| ID | Interface | Used for | Access needed |
| --- | --- | --- | --- |
| EI-01 | [Instagram API with Instagram Login](https://developers.facebook.com/docs/instagram-platform/api-reference/instagram-user/insights) | Profile, followers, account and media insights, follower demographics | Meta app with `instagram_business_basic` and `instagram_business_manage_insights`; app review; Business or Creator account |
| EI-02 | YouTube Data API v3 | Channel title, subscribers, views, recent videos | Google Cloud project, OAuth consent screen |
| EI-03 | [YouTube Analytics API](https://developers.google.com/youtube/analytics/dimensions) | Viewer age group, gender, country | Channel owner OAuth; Google verification for sensitive scopes |
| EI-04 | [TikTok Login Kit + Display API](https://developers.tiktok.com/doc/tiktok-api-v2-get-user-info/) | Followers, likes, video count, recent video stats | TikTok developer app with `user.info.basic`, `user.info.profile`, `user.info.stats`, `video.list`; app review |
| EI-05 | Resend | Transactional email | API key, verified sending domain |
| EI-06 | Google OAuth | Sign in with Google | Same Google Cloud project |

- **IF-01** Each integration SHALL sit behind one adapter with the same output shape (followers, engagement inputs, demographics where present), so a platform can be added or swapped without touching the UI.
- **IF-02** API calls SHALL respect each platform's rate limits and retry with backoff, at most 3 times.
- **IF-03** Raw API responses SHALL NOT be shown to users; only the normalised snapshot is stored.

## Non-functional requirements

| ID | Area | Requirement | How we check it |
| --- | --- | --- | --- |
| NFR-01 | Performance | Main pages SHALL reach Largest Contentful Paint under 2.5 s on a mid-range phone over 4G | Lighthouse in CI |
| NFR-02 | Performance | Creator search SHALL return in under 1 s at 10,000 creators | Load test with seeded data |
| NFR-03 | Security | All traffic over HTTPS; row-level security on every table; no service keys in the browser | Security review checklist before launch |
| NFR-04 | Security | Platform tokens encrypted at rest; secrets only in environment variables | Code review |
| NFR-05 | Security | Sign-in and apply endpoints rate limited | Automated test |
| NFR-06 | Privacy | Users SHALL export and delete their data from settings | End-to-end test |
| NFR-07 | Availability | 99.5% monthly uptime target for the pilot | Uptime Kuma checks; vmalert alerts to Telegram |
| NFR-08 | Reliability | Nightly database backup to SeaweedFS, kept 7 days; failed jobs retried and logged; API p95 latency and error rate alerted | Restore test once before launch |
| NFR-09 | Usability | Works on screens from 360 px wide; WCAG 2.1 AA contrast and keyboard use | Playwright and axe checks |
| NFR-10 | Localisation | All UI text in Arabic, English and Kurdish translation files; right-to-left layout for Arabic and Kurdish; user picks the language | End-to-end tests run in all three languages |
| NFR-11 | Maintainability | Lint, type check and tests pass on every pull request; requirement IDs referenced in tests | GitHub Actions |

## Environments, deployment, assumptions

| Environment | Purpose | How it runs |
| --- | --- | --- |
| Dev | Local work with Claude Code | `./mvnw spring-boot:run` + `next dev`; Postgres, SeaweedFS and other services from Docker Compose |
| Test | Automated tests in CI | Testcontainers Postgres 16; plain-text logs |
| Production | Pilot users | One server with Docker Compose: API, frontend, Postgres, SeaweedFS, VictoriaMetrics, vmalert, Alertmanager, Grafana, Elasticsearch, Filebeat, Uptime Kuma, behind a reverse proxy with TLS |

- Database changes ship only as migration files reviewed in a pull request.
- Merging to `main` builds Docker images in GitHub Actions; production pulls and restarts them after tests pass.
- Platform developer apps run in sandbox or test mode until their reviews pass; until then only test accounts can connect.

**Assumptions**

- Meta, Google and TikTok approve the developer apps with the scopes listed in External interfaces.
- One server with about 8 GB of memory runs the whole Compose stack for the pilot; Elasticsearch is the largest consumer.
- Launch market is Iraq only: Arabic, English and Kurdish, all amounts in IQD. The pilot runs on one server.
