---
type: plan-snapshot
source: https://linear.app/thecreatorspace/project/wasla-162ac84cafd5
snapshot: 2026-12-14
---
# Roadmap - milestones and Linear issues

> Snapshot of Linear project "Wasla" (team "The Creator space", key THE). Linear is the source for
> status, priority and order; this list only says what exists and which milestone it belongs to.
> Work in progress has a record in [../../work/_index.md](../../work/_index.md). The breakdown of every issue into small tasks, and the build order, is in [tasks.md](tasks.md).

## 1. Spec and stack
Docs signed off, repo and Compose stack running, schema with RLS, auth with roles, platform developer apps applied for.

- THE-2 Review and sign off BRD, PRD and SRS
- THE-3 Decide launch market, languages and currencies (done, see [decisions](decisions.md))
- THE-4 Apply for Meta developer app (Instagram API)
- THE-5 Set up Google Cloud project and OAuth verification (YouTube + Google sign-in)
- THE-6 Apply for TikTok developer app (Login Kit + Display API)
- THE-7 Scaffold repo: Spring Boot 4.1 API and Next.js frontend
- THE-8 Docker Compose dev stack: PostgreSQL 16 and SeaweedFS
- THE-9 Flyway schema and row-level security policies
- THE-10 Auth: sign-up, Google sign-in, roles and email verification
- THE-11 Monitoring, alerting and logging stack
- THE-12 CI: lint, type check, tests and Docker images in GitHub Actions
- THE-35 Localisation setup: Arabic, Kurdish and English with RTL
- THE-36 UI foundation: daisyUI theme, app shell and restyled auth pages
- THE-37 Sign-up documents and account review

## 2. Core marketplace
A brand and a creator go from sign-up to a completed, marked-paid deal.

- THE-13 Brand and creator profiles
- THE-14 Brands publish campaigns
- THE-15 Creators browse campaigns and apply
- THE-16 Brands review applicants: shortlist, accept or reject
- THE-17 Creator search with filters, sort and invite
- THE-18 Deals and contract terms
- THE-19 Deliverables: submit, approve or request changes
- THE-20 Payment status tracking
- THE-21 Deal messages with attachments
- THE-22 In-app and email notifications
- THE-23 Admin panel: users, deals and disputes
- THE-38 Settings: language, account, data export and account deletion
- THE-39 Reports for brands, creators and admins

## 3. Real creator stats
Creators connect YouTube, Instagram and TikTok; daily snapshots feed profiles, search and the Verified badge. YouTube first, then Instagram, then TikTok as each review clears.

- THE-24 Stats adapter, daily sync job and snapshots
- THE-25 Show verified stats on profiles and in search
- THE-26 YouTube connection and stats
- THE-27 Instagram connection and stats
- THE-28 TikTok connection and stats

## 4. Pilot, then payments
Launch to hand-recruited brands and creators; 20 signed contracts is the gate; then choose a payment provider.

- THE-29 Production server, deploys and backups
- THE-30 Launch readiness: security review, privacy and accessibility
- THE-31 Recruit pilot brands and creators
- THE-32 Run the pilot and measure against BRD targets
- THE-33 Choose payment provider and commission model for v2
- THE-34 Lawyer review of standard contract terms (Iraq)
