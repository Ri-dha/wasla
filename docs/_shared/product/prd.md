---
type: spec-snapshot
source: https://claude.ai/artifact/NSns4SpucNztA69SWeVuCu
snapshot: 2026-12-14 (doc rev 20)
---

# Wasla: Product Requirements (PRD)

> Snapshot, not the source. The live doc is the link in `source:` above; if they disagree, the live doc wins. Refresh with the steps in [../../stages/01_spec/CONTEXT.md](../../stages/01_spec/CONTEXT.md).

Dec 10, 2026 · @Ridha

## Overview and goals

Wasla version 1 is a web app where a brand and a creator can go from first contact to a finished, marked-paid deal, with creator stats pulled from Instagram, TikTok and YouTube. Business goals, targets and scope are in the [Wasla BRD](https://claude.ai/artifact/ErBgAnkg6CJe8Y7swrZv3v); this doc says what to build.

Product goals for v1:

1. A brand can publish a campaign in under 10 minutes.
2. A creator can sign up, connect one platform and apply to a campaign in under 15 minutes.
3. Every stat shown on a creator profile comes from a connected platform account and shows when it was last refreshed.
4. Every deal has one shared record: terms, deliverables, messages and payment status.

## Users and personas

Three roles share one app; a user account has exactly one role.

| Role | Example persona | Main jobs in the app |
| --- | --- | --- |
| Brand | Sara, marketing lead at a skincare brand with a small budget per campaign | Post campaigns, search creators, review stats, sign deals, approve content, mark payments |
| Creator | Ali, food creator with 40k Instagram and 15k TikTok followers | Show verified stats, browse campaigns, apply, deliver posts, track payments |
| Admin | Platform owner | Review new accounts, suspend bad actors, view any deal, settle disputes |

Agencies that manage several creators or brands are not a separate role in v1; an agency signs up as a brand.

## User journeys

A deal starts either from a creator applying to a campaign or from a brand inviting a creator it found in search; after that, both routes follow the same steps.

_(Diagram in the live doc: deal journey · 2 entry routes, 1 review loop.)_

A deal is complete when every deliverable is approved and every payment is confirmed by the creator. Change requests loop back to the creator, up to the revision count in the terms.

## Functional requirements by feature

Must items ship in v1; Should items ship if time allows before the pilot.

**Accounts and profiles**

| ID | Requirement | Priority |
| --- | --- | --- |
| A1 | Sign up with email or Google; choose Brand or Creator at sign-up | Must |
| A2 | Email verification and password reset | Must |
| A3 | Brand profile: name, logo, website, industry, country, description | Must |
| A4 | Creator profile: display name, photo, bio, niches (up to 3), country, city, languages, rate card per platform and format | Must |
| A5 | Creator profile shows connected platforms and their stats with a "last updated" date | Must |
| A6 | Public creator profile link that a creator can share | Should |

**Campaigns**

| ID | Requirement | Priority |
| --- | --- | --- |
| C1 | Brand creates a campaign: title, brief, platforms, deliverable types (post, reel, story, video), budget range, niches, target country, follower minimum, application deadline, content due date | Must |
| C2 | Campaign states: draft, open, closed, completed | Must |
| C3 | Creators browse and filter open campaigns by platform, niche, budget and country | Must |
| C4 | Creator applies with a short pitch and a proposed price; a creator with no connected account can apply, shown as Unverified and ranked below verified creators | Must |
| C5 | Brand sees applicants with their stats side by side; can shortlist, accept or reject | Must |
| C6 | Brand can invite a specific creator to a campaign | Must |

**Creator search**

| ID | Requirement | Priority |
| --- | --- | --- |
| S1 | Search creators on the platform by platform, follower range, engagement rate, niche, country, language and price | Must |
| S2 | Sort by followers, engagement rate or newest | Must |
| S3 | Save creators to a brand's shortlist | Should |

**Deals: contracts and deliverables**

| ID | Requirement | Priority |
| --- | --- | --- |
| D1 | Accepting an application or invite creates a deal with draft terms: deliverables, price, due dates, usage rights, revision count | Must |
| D2 | Either side can edit draft terms; both must click Accept; accepted terms are locked and stored as a version | Must |
| D3 | Creator submits each deliverable as a post link plus optional screenshot | Must |
| D4 | Brand approves a deliverable or requests changes with a note, within the agreed revision count | Must |
| D5 | Deal states: negotiating, active, in review, completed, cancelled, disputed | Must |
| D6 | Message thread per deal, with file attachments | Must |
| D7 | Either side can raise a dispute, which flags the deal for the admin | Should |

**Payment tracking**

| ID | Requirement | Priority |
| --- | --- | --- |
| P1 | Each deal has one or more payment entries: amount in IQD, due date | Must |
| P2 | Brand marks a payment as paid, with an optional reference or receipt | Must |
| P3 | Creator confirms receipt; payment states: pending, marked paid, confirmed, overdue | Must |
| P4 | Overdue is set automatically after the due date | Must |
| P5 | Each side sees a totals view: owed, paid, overdue | Should |

**Notifications and admin**

| ID | Requirement | Priority |
| --- | --- | --- |
| N1 | In-app and email notices for: new application, accepted or rejected, terms changed, deliverable submitted, changes requested, payment marked or overdue, new message | Must |
| AD1 | Admin list of users with suspend and verify actions | Must |
| AD2 | Admin view of any deal and its dispute flag | Must |
| AD3 | Admin dashboard counts: users, campaigns, deals by state | Should |

## Data model

Twelve core tables cover v1; the deal is the centre that contracts, deliverables, payments and messages hang from.

| Entity | Key fields | Belongs to |
| --- | --- | --- |
| User | email, role (brand, creator, admin), status |  |
| BrandProfile | name, logo, website, industry, country | User |
| CreatorProfile | display name, bio, niches, country, languages | User |
| SocialAccount | platform, handle, encrypted access and refresh tokens, connected at | CreatorProfile |
| StatsSnapshot | followers, avg views, avg likes, avg comments, engagement rate, audience country and age split, taken at | SocialAccount |
| RateCard | platform, format, price, currency | CreatorProfile |
| Campaign | title, brief, platforms, deliverable types, budget range, filters, deadlines, state | BrandProfile |
| Application | pitch, proposed price, state (applied, shortlisted, accepted, rejected, invited) | Campaign, CreatorProfile |
| Deal | state, accepted terms version, total price, currency | Campaign, BrandProfile, CreatorProfile |
| ContractTerms | version, deliverables list, due dates, usage rights, revisions, accepted by brand at, accepted by creator at | Deal |
| Deliverable | type, platform, due date, post URL, state (todo, submitted, changes requested, approved) | Deal |
| Payment | amount, currency, due date, state, reference, marked paid at, confirmed at | Deal |

Messages (per deal) and Notifications (per user) are two more simple tables. Stats are stored as snapshots over time, so profiles can later show growth.

## Platform stats integration

Creators connect each account with the platform's own login (OAuth); we store the tokens encrypted and refresh stats once a day. TikTok gives the least: follower and like counts but no audience breakdown, so TikTok profiles show reach and engagement only.

| Platform | API | What we can show | Limits to know |
| --- | --- | --- | --- |
| [Instagram](https://developers.facebook.com/docs/instagram-platform/api-reference/instagram-user/insights) | Instagram API with Instagram Login (Business Login for Instagram) | Followers, reach, views, likes, comments, shares, saves, follower demographics (age, gender, country, city) | Business or Creator accounts only; demographics need 100+ followers; Meta app review required for insights permissions |
| [YouTube](https://developers.google.com/youtube/analytics/dimensions) | YouTube Data API (public counts) + YouTube Analytics API (channel owner reports) | Subscribers, views, video count, viewer age group, gender, country, city | Google OAuth consent screen verification needed for analytics scopes |
| [TikTok](https://developers.tiktok.com/doc/tiktok-api-v2-get-user-info/) | Login Kit + Display API (`user.info.stats`, video list) | Followers, total likes, video count, views and likes per recent video | No audience demographics; TikTok app review required before going live |

Rules for how stats appear:

- Engagement rate = (likes + comments) on the last 12 posts or videos, divided by posts, divided by followers. One formula across platforms so brands can compare.
- Each stat shows its "last updated" time; stats older than 7 days show a warning and the creator is asked to reconnect.
- If a token expires or is revoked, the account shows "Disconnected" and its stats are hidden from search.
- A creator can disconnect an account at any time; we then delete its tokens.

Developer apps with Meta, Google and TikTok should be registered in phase 1, because reviews can take weeks.

## Non-functional requirements

| Area | Requirement |
| --- | --- |
| Security | Platform tokens encrypted at rest; passwords handled by the auth provider; role checks on every API call and database row (a brand never sees another brand's deals) |
| Privacy | Privacy policy and terms pages; a user can delete their account and data; only the stats needed are stored |
| Performance | Pages load in under 2 seconds on a 4G phone; creator search returns in under 1 second for up to 10,000 creators |
| Devices | Responsive web app usable on phones and desktops |
| Language | Arabic, English and Kurdish at launch, switchable per user; right-to-left layout for Arabic and Kurdish |
| Reliability | Daily database backups; stats refresh jobs retry on failure and log errors |
| Audit | Every change to contract terms and payment status is stored with who and when |

## Tech stack, milestones, decisions

Stack: a Java 25 Spring Boot 4.1 API on PostgreSQL 16 with row-level security, a Next.js frontend, SeaweedFS for files, and a self-hosted monitoring and logging stack. Full details are in the [Wasla SRS](https://claude.ai/artifact/LwAVEZi2pkcpNYSd23kXod).

**Milestones** (order only, no dates yet)

1. Project setup: repo, Docker Compose, Flyway schema with RLS, auth with brand and creator roles; register Meta, Google and TikTok developer apps.
2. Profiles and campaigns: A1 to A5, C1 to C6.
3. Creator search: S1, S2.
4. Deals: D1 to D6, P1 to P4, N1.
5. Stats connections: YouTube first, then Instagram, then TikTok as their reviews clear.
6. Admin, polish, pilot launch.

**Decisions**

- Launch in Iraq, in Arabic, English and Kurdish.
- All amounts in IQD while the platform serves Iraq.
- Creators without a connected account can apply, marked Unverified.
