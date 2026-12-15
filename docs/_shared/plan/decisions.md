---
description: Product and stack decisions Ridha has already made; don't reopen them
---
# Decisions already made

Decided by Ridha, 2026-12-10, unless dated otherwise. The BRD's "Phasing and decisions" section is the product source.

| Area | Decision |
|---|---|
| Market | Iraq only at launch |
| Languages | Arabic (default), English, Kurdish Sorani; right-to-left |
| Currency | IQD only, stored as whole dinars |
| Money in v1 | track payment status only; no money moves through the platform |
| Commission | from both brand and creator, once payments go live (v2) |
| Legal | a lawyer in Iraq reviews contract terms before the pilot |
| Pilot | BRD targets kept; 20 signed contracts is the gate |
| Unverified creators | may apply, ranked lower |
| Creator stats | from the platforms' APIs (Instagram, TikTok, YouTube), never self-reported |
| Hosting | one ~8 GB server, everything self-hosted in Docker Compose |
| Backend | Java 25, Spring Boot 4.1, Maven wrapper, PostgreSQL 16 with RLS, Flyway, Spring Data JPA |
| Frontend | Next.js (Next.js + Supabase was rejected) |
| UI components | daisyUI 5 on Tailwind CSS 4, replacing the shadcn/ui-style components (2026-12-14) |
| Page designs | the canvas in [../design/CONTEXT.md](../design/CONTEXT.md), approved 2026-12-14 |
| Sign-up documents | brand: trade licence or company registration; creator: national ID or passport (2026-12-14) |
| Account review | an admin approves the document; until then the account can log in and edit its profile but cannot publish a campaign or apply (2026-12-14) |
| Schema | THE-9 delivered the RLS framework; each table ships in its own feature's migration (2026-12-14) |
| Reports | payment and deal reports before the pilot; per-post numbers after platform stats (2026-12-14) |
| Demo first | every approved page is built in the website on dummy data before its backend exists; pages are wired to the real API feature by feature ([web-pages](../conventions/web-pages.md)) (2026-12-14) |
| Merging | Claude merges task pull requests into `dev` once CI is green, until Ridha says stop; `dev` to `main` stays Ridha's call (2026-12-14) |
| Branches | work merges into `dev` by pull request; `dev` merges into `main` after each feature (2026-12-14) |
| Storage, ops | SeaweedFS (S3); vmalert, Alertmanager to Telegram, Grafana, Uptime Kuma; JSON logs via Filebeat to Elasticsearch + Kibana |
