# 02_build - code, migrate, test the brief

One job: make the approved brief true in `api/` and `web/`, with tests.

## Inputs
- Working (this run): `docs/work/THE-n-<slug>/CONTEXT.md` (status must be `approved`)
- Reference (every run): `../../../api/CONTEXT.md`
- Reference (every run): `../../../web/AGENTS.md`
- Reference (every run): `../../_shared/conventions/testing.md`
- Reference (if it adds tables or queries): `../../_shared/conventions/tenancy-rls.md`
- Reference (if it touches sign-in or sessions): `../../_shared/conventions/auth.md`
- Reference (if it adds screens or text): `../../_shared/conventions/i18n.md`
- Reference (if it touches the website): `../../_shared/conventions/web-pages.md`
- Reference (if it stores or shows files): `../../_shared/conventions/files.md`
- Reference (if it reads profiles or reference lists): `../../_shared/conventions/profiles.md`
- Reference (if it touches campaigns or adds a scheduled job): `../../_shared/conventions/campaigns.md`
- Reference (if it changes the API's shape): `../../_shared/conventions/api-client.md`

Do NOT load: the full specs (the brief names the sections), other issues' records, `node_modules/`.

## Process
1. If the brief is missing or not `approved`, stop and say which.
2. Build one task at a time. Branch from `dev` as `the-<n>-<task-id>-<slug>` (or the branch the brief names). Never branch from or commit to `main`.
3. Build in the order: migration with RLS policies, entities and repositories, service, controller, then `npm run api:pull && npm run api:types`, then screens with all three languages.
4. Write the tests the brief lists. Each new table gets an RLS test.
5. Run the checks below. Record what changed and any deviation from the brief under "Built" in the brief, and set `status: built`.

## Outputs
- Code and tests in `api/` and `web/`
- The brief's "Built" section, `status: built`

## Check
A script: `cd api && ./mvnw verify` and `cd web && npm test && npm run lint && npx next typegen && npm run typecheck && npm run build` both pass. If either fails, fix and re-run; nothing ships on a red build.
