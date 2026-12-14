---
description: The commands that must pass before a change ships, and what CI runs
---
# Testing

Before any pull request, both must pass (CI runs the same, see `.github/workflows/ci.yml`):

```sh
cd api && ./mvnw verify                 # unit tests + integration tests (Docker for Testcontainers)
cd web && npm run lint && npx next typegen && npm run typecheck && npm run build
```

- Unit tests end in `Test`; integration tests end in `IT` and extend `IntegrationTest`, which boots
  PostgreSQL 16 with the same roles as Compose.
- Each new table gets an RLS test: another user cannot read or change its rows.
- Name the requirement a test covers (FR-xx, NFR-xx from the SRS) in its display name or a comment.
- Cloud containers without JDK 25 can copy one from the `eclipse-temurin:25-jdk` image.
