---
description: The commands that must pass before a change ships, and what CI runs
---
# Testing

Before any pull request, both must pass (CI runs the same, see `.github/workflows/ci.yml`):

```sh
cd api && ./mvnw verify                 # unit tests + integration tests (Docker for Testcontainers)
cd web && npm test && npm run lint && npx next typegen && npm run typecheck && npm run build
```

- Unit tests end in `Test`; integration tests end in `IT` and extend `IntegrationTest`, which boots
  PostgreSQL 16 with the same roles as Compose.
- Each new table gets an RLS test: another user cannot read or change its rows.
- Name the requirement a test covers (FR-xx, NFR-xx from the SRS) in its display name or a comment.
- Website tests are Vitest (`npm test`): the demo data rules, the format helpers, and a check that
  the three languages have identical keys.
- No local JDK 25? Run the API build in Docker from the repo root:
  `docker run --rm -v "$PWD":/work -w /work/api -v wasla-m2:/root/.m2 -v /var/run/docker.sock:/var/run/docker.sock -e TESTCONTAINERS_HOST_OVERRIDE=host.docker.internal -e TESTCONTAINERS_RYUK_DISABLED=true eclipse-temurin:25-jdk ./mvnw -B -q verify`
- To drive the API by hand in the dev profile, read verification and reset links from the API's
  log. A log line does not carry the recipient next to the link, so match links by token, not by
  email address.
- Check a page in a browser before calling it done: English, Arabic (right-to-left) and a 375px
  wide viewport.
