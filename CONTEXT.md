# Wasla - how one issue moves

The flow in one line: brief the Linear issue, build it in `api/` and `web/`, ship it as a pull request.

| Stage | Job |
|---|---|
| [01_spec](docs/stages/01_spec/CONTEXT.md) | turn an issue into a brief |
| [02_build](docs/stages/02_build/CONTEXT.md) | code, migrate, test the brief |
| [03_ship](docs/stages/03_ship/CONTEXT.md) | pull request, CI, merge |

Branches: work branches come from `dev` and merge back into `dev` by pull request; after every feature or large change, `dev` merges into `main` by its own pull request. `main` is what is released.

The unit of work is one Linear issue (THE-n). Its record is `docs/work/THE-n-<slug>/CONTEXT.md`, copied from [the template](docs/_templates/issue/CONTEXT.md). The record's `status:` line is the state on disk: `briefed -> approved -> built -> in-review -> done`.

Factory (stable, every issue): `docs/_shared/` (product specs, plan, conventions).
Product (new each issue): the record in `docs/work/`, plus the code it changes in `api/` and `web/`.

Linear stays the source of truth for priority and assignment; the specs' live docs stay the source for requirements. The repo holds snapshots so an agent can read them without a connector.
