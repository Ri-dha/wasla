# 03_ship - pull request, CI, merge

One job: get the built change reviewed and merged into `dev`, then released to `main`.

## Inputs
- Working (this run): `docs/work/THE-n-<slug>/CONTEXT.md` (status must be `built`)
- Reference (every run): `../../_shared/conventions/testing.md`

Do NOT load: the specs; other issues' records.

## Process
1. If the brief is not `built`, stop and say so.
2. Open one pull request per task into `dev`, titled `THE-n <task-id>: <task>`. Body: what changed, the requirement IDs covered, the tests, and any strings that need a native Arabic or Kurdish review. Link the brief.
3. Set `status: in-review` and the PR link in the brief; run `python -I docs/_tools/index.py docs/work`.
4. Fix CI failures and review comments on the same branch.
5. After Ridha merges into `dev`: set `status: done`, regenerate the index, and move the Linear issue to Done.
6. After every feature or large change lands in `dev` with CI green, open a pull request from `dev` into `main` titled `Release: <what it contains>`. Nothing reaches `main` any other way.

## Outputs
- A pull request on GitHub; the brief's `pr:` and `status:` lines

## Check
Ridha merges the pull request into `dev`, and then the `dev` to `main` pull request, each with CI green. Only a person merges.
