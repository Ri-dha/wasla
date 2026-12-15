# 01_spec - turn an issue into a brief

One job: write the brief for one Linear issue, so the build starts from an approved, editable plan.

## Inputs
- Working (this run): the Linear issue THE-n (title, description, comments), read through the Linear connector or pasted by Ridha
- Reference (every run): `../../_shared/plan/roadmap.md`
- Reference (every run): `../../_shared/plan/decisions.md`
- Reference (every run): `../../_templates/issue/CONTEXT.md`
- Reference (every run): the issue's phase in `../../_shared/plan/tasks.md`
- Reference (if it has screens): `../../_shared/design/CONTEXT.md`
- Reference (as named by the issue): the matching sections of `../../_shared/product/prd.md` and `../../_shared/product/srs.md`
- Reference (as the issue touches them): files in `../../_shared/conventions/`

Do NOT load: the whole BRD, PRD and SRS at once; other issues' records; code in `api/` or `web/` beyond the files the brief will name.

## Process
1. If the issue can't be read, stop and say so.
2. Copy `docs/_templates/issue/` to `docs/work/THE-n-<slug>/` and fill it: requirement IDs (FR-xx, NFR-xx), scope, out of scope, the API, data and screens it changes, the tests that prove it, open questions.
3. List the issue's tasks from `tasks.md` under Scope, by task ID. Each task is a Linear sub-issue of THE-n titled `<ID> <task>`, and later one pull request.
4. Keep the brief under one screen. Point at spec sections; don't copy them.
5. Set `status: briefed`, then run `python -I docs/_tools/index.py docs/work`.
6. Refreshing the specs (only when Ridha says a live doc changed): export each changed doc to Markdown, replace the body below the snapshot note in `docs/_shared/product/`, and update `snapshot:` in the frontmatter.

## Outputs
- `docs/work/THE-n-<slug>/CONTEXT.md` (the brief)

## Check
Ridha reads the brief and answers its open questions. When they approve, set `status: approved`. Edit the brief in place; the build reads whatever is there.
