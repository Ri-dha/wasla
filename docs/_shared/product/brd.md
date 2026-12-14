---
type: spec-snapshot
source: https://claude.ai/artifact/ErBgAnkg6CJe8Y7swrZv3v
snapshot: 2026-12-14 (doc rev 15)
---

# Wasla: Business Requirements (BRD)

> Snapshot, not the source. The live doc is the link in `source:` above; if they disagree, the live doc wins. Refresh with the steps in [../../stages/01_spec/CONTEXT.md](../../stages/01_spec/CONTEXT.md).

Dec 10, 2026 · @Ridha

## Executive summary

We will build Wasla, a two-sided marketplace where brands find creators, agree sponsorship deals and manage them to completion in one place. Brands publish campaigns or search for creators directly; creators apply; both sides sign a simple contract, track deliverables and see payment status.

The edge over manual outreach (DMs, spreadsheets, screenshots of stats) is trust: creator statistics come straight from Instagram, TikTok and YouTube, not from self-reported numbers. Version 1 tracks payments but does not move money; settlement comes in a later phase.

## Problem and opportunity

Sponsorship deals today run on DMs, email and spreadsheets, and both sides pay for that in time and risk.

| Side | Pain today | What the platform gives them |
| --- | --- | --- |
| Brands | Hard to find relevant creators; stats are screenshots that can be faked; deals tracked by hand | Searchable creator profiles with verified platform stats; one place for campaigns, contracts and deliverables |
| Creators | Hard to reach brands; unclear terms; chasing late payments | A feed of open campaigns; clear written terms; visible payment status per deal |

The opportunity is to own the deal workflow end to end. Once deals run through the platform, adding payment settlement later turns it into a revenue stream.

## Business objectives and success metrics

The first goal is proof that real deals close on the platform; growth targets come after. The targets below are starting guesses to revise after the pilot.

| Objective | Metric | Pilot target (first 3 months after launch) |
| --- | --- | --- |
| Supply: creators join and connect accounts | Creators with at least one verified platform | 100 |
| Demand: brands post real campaigns | Brands with a published campaign | 10 |
| Matching works | Campaigns that receive 5 or more applications | 60% |
| Deals close | Contracts signed on the platform | 20 |
| Deals finish | Contracts with all deliverables approved and marked paid | 15 |
| Trust | Disputes or reported no-shows per completed deal | under 10% |

## Target customers and stakeholders

Two customer groups, plus the people who run and connect to the platform.

| Group | Who they are | What they need from v1 |
| --- | --- | --- |
| Brands | Small and mid-size brands and agencies that sponsor creators but have no influencer tool | Post a campaign in minutes, find and compare creators, track deals |
| Creators | Micro and mid-tier creators (roughly 5k to 500k followers) on Instagram, TikTok or YouTube | Find paid work, prove their reach, get clear terms and paid on time |
| Platform admin (Ridha) | Runs the marketplace | Approve or suspend accounts, see deals, step in on disputes |
| Social platforms | Meta, TikTok, Google | Their API terms and app reviews must be met for stats access |

Launch market: Iraq only. The app ships in Arabic, English and Kurdish, and every deal is priced in Iraqi dinar (IQD).

## Business model and revenue

The platform is free in v1 to build both sides of the market; revenue starts once payments settle through it.

| Phase | Revenue source | Notes |
| --- | --- | --- |
| v1 (pilot) | None | Free for brands and creators; focus on closed deals |
| v2 (payments live) | Commission on each deal paid through the platform | Charged to both the brand and the creator; rates set after the pilot |
| Later | Brand subscription for advanced search and analytics | Paid creator discovery data (from a third-party provider) can sit in this tier |

Keeping v1 free means the main costs are hosting, domain and any paid APIs, which should stay low until the pilot ends.

## Scope: in and out for v1

Version 1 covers the whole deal from discovery to "marked paid", but no money moves through the platform.

**In scope**

- Sign-up and login as a brand or a creator
- Creator profiles with connected Instagram, TikTok and YouTube accounts and their stats
- Brand profiles
- Campaigns: create, publish, close
- Applications: creators apply with a pitch and rate; brands shortlist, accept or reject
- Creator search with filters (platform, followers, engagement, niche, location)
- Brand invites a creator directly from search
- Contracts: simple terms agreed by both sides in the app
- Deliverables: creator submits a post link, brand approves or requests changes
- Payment tracking: amount, due date, status (pending, paid, overdue)
- In-app messages per deal
- Email notifications for key events
- Basic admin panel

**Out of scope for v1**

- Moving or holding money (escrow, payouts, invoices)
- Searching creators who have not joined the platform
- Mobile apps (the web app works on phones)
- Legally binding e-signatures
- Campaign performance reports after posting

## Constraints, assumptions, risks

**Constraints**

- One founder building with Claude Code; the stack must be simple to run and cheap to host.
- Stats access depends on each platform's API rules and app review.
- A lawyer in Iraq reviews the standard contract terms before the pilot starts.

**Assumptions**

- Creators will connect their social accounts to prove their stats.
- Brands will use the platform before payments are built in, because finding and managing creators is valuable on its own.

**Risks**

| Risk | Impact | Mitigation |
| --- | --- | --- |
| Platform API review is slow or refused (Meta, TikTok) | No verified stats at launch | Apply for developer access early; launch with YouTube first if others lag; allow a "not yet verified" profile |
| Instagram stats need a Business or Creator account | Personal-account creators cannot connect | Show creators how to switch in a short guide |
| Cold start: few brands or few creators | Empty marketplace | Recruit a small group of both by hand for the pilot |
| Deals agreed on the platform, then paid outside it | No commission later | Make payment tracking and dispute support worth staying for |
| Fake engagement (bought followers) | Brands lose trust | Show engagement rate, not only follower count; flag sudden spikes |
| Personal data and platform tokens leak | Legal and trust damage | Encrypt tokens, keep the minimum data, publish a privacy policy |

## Phasing and decisions

The pilot in phase 3 decides whether payments are worth building; no dates are set yet.

_(Diagram in the live doc: roadmap · 4 phases, 3 gates.)_

Each phase starts only when the gate before it is met; the pilot gate reuses the 20 signed contracts target above.

**Decisions**

- Launch market: Iraq first.
- Languages: Arabic, English and Kurdish.
- Currency: IQD only while the platform serves Iraq.
- Commission: paid by both the brand and the creator once payments go live.
- Legal: contract terms get a lawyer's review in Iraq before the pilot.
- Pilot targets: as in the objectives table.
