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
| Storage, ops | SeaweedFS (S3); vmalert, Alertmanager to Telegram, Grafana, Uptime Kuma; JSON logs via Filebeat to Elasticsearch + Kibana |
