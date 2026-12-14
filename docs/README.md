# docs - the Wasla workspace

Everything an agent or a person needs besides the code: the specs, the plan, the rules, and one record per issue in progress. Start at the repo's [AGENTS.md](../AGENTS.md); the pipeline is in [CONTEXT.md](../CONTEXT.md).

Layout follows ICM (Interpretable Context Methodology, via the icm-architect skill): `_shared/` is stable reference, `stages/` holds the contracts, `work/` holds the records, `_templates/` and `_tools/` are for the workspace itself.

Broken on purpose: the stages write code into `api/` and `web/`, not into a stage `output/` folder, because the build expects the code there. Each stage's output is named in its contract.
