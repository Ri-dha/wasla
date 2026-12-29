# Wasla - agent entry

Wasla (وصلة) is a brand-creator sponsorship marketplace for Iraq: a Spring Boot API (`api/`), a Next.js website (`web/`) and a Docker Compose stack, built one Linear issue at a time.

## Where things live

| Folder | What it holds |
|---|---|
| `api/` | Java 25 / Spring Boot API; module map in [api/CONTEXT.md](api/CONTEXT.md) |
| `web/` | Next.js website; read [web/AGENTS.md](web/AGENTS.md) before touching it |
| `infra/`, `compose.yaml` | Postgres role set-up, SeaweedFS, the Compose stack |
| `docs/_shared/product/` | BRD, PRD, SRS snapshots (requirement IDs FR-xx, NFR-xx live in the SRS) |
| `docs/_shared/plan/` | milestones and Linear issues, decisions already made, the build broken into small tasks |
| `docs/_shared/design/` | the approved page designs and the daisyUI theme |
| `docs/_shared/conventions/` | rules every change follows: tenancy/RLS, auth, files, profiles, campaigns and jobs, deals, notifications, platform stats, i18n, web pages, API client, testing |
| `docs/stages/` | the pipeline one issue goes through: spec, build, ship |
| `docs/work/` | one record per Linear issue in progress; [index](docs/work/_index.md) |
| `docs/_templates/`, `docs/_tools/` | the blank issue record; link and index scripts |

## Route by task

| If | Go to | Then stop at |
|---|---|---|
| starting a Linear issue (THE-n) | [01_spec](docs/stages/01_spec/CONTEXT.md) | Ridha approves the brief |
| the brief is approved | [02_build](docs/stages/02_build/CONTEXT.md) | build and tests pass |
| the build passes | [03_ship](docs/stages/03_ship/CONTEXT.md) | Ridha merges the PR |
| asked for status | [docs/work/_index.md](docs/work/_index.md), then Linear | report what exists |
| asked "what's next?" or "what's the plan?" | [docs/_shared/plan/tasks.md](docs/_shared/plan/tasks.md) | the phase you need |
| asked "what does the product need?" | [docs/_shared/product/](docs/_shared/product/prd.md) | the section you need, not the whole doc |
| a quick fix with no Linear issue | [02_build](docs/stages/02_build/CONTEXT.md) with the conventions | build and tests pass |

## The rules

- Nothing moves to the next stage until the last one's check passes.
- Branch from `dev` and open pull requests into `dev`; `main` only takes pull requests from `dev`.
- Every new table enables row-level security in its own migration: [tenancy-rls](docs/_shared/conventions/tenancy-rls.md).
- Load only what a stage's contract lists. Don't read all of `docs/_shared/` at once.
- Website pages read from the data layer in `web/src/lib/data/`, never from hard-coded values: [web-pages](docs/_shared/conventions/web-pages.md).
- Run `python -I docs/_tools/links.py . --skip api web infra` after editing anything under `docs/`.
