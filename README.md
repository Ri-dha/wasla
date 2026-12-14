# Wasla

Wasla (وصلة) connects Iraqi brands with content creators for sponsorship deals: brands publish
campaigns, creators apply with verified platform stats, and both sides agree terms, deliverables
and payment tracking in IQD. Arabic, Kurdish (Sorani) and English, with right-to-left layout.

| Part | Stack | Folder |
| --- | --- | --- |
| API | Java 25, Spring Boot 4.1, Spring Data JPA, Flyway, Spring Security (JWT) | `api/` |
| Database | PostgreSQL 16 with row-level security for tenancy | `api/src/main/resources/db/migration` |
| Website | Next.js 16 (TypeScript), Tailwind CSS 4, shadcn/ui-style components | `web/` |
| Object storage | SeaweedFS (S3 API) | `infra/seaweedfs` |
| Running it | Docker Compose on one server | `compose.yaml` |

## Run it locally

You need Docker, JDK 25 and Node.js 22.

```sh
cp .env.example .env              # dev defaults; change every secret on a server
docker compose up -d              # PostgreSQL 16 and SeaweedFS

cd api && ./mvnw spring-boot:run  # API on http://localhost:8080 (Swagger UI at /swagger-ui.html)
cd web && npm install && npm run dev   # website on http://localhost:3000
```

The dev profile does not send email: the verification link is printed in the API's console.

To run everything in containers instead: `docker compose --profile app up -d --build`. There the
API runs in the prod profile: it refuses to start with a missing secret or a dev default from
`.env.example`, and it never logs verification links. Set real secrets in `.env`, or set
`WASLA_SPRING_PROFILE=dev` to try the stack on your own machine.

## Tests

```sh
cd api && ./mvnw verify            # unit tests + integration tests (needs Docker for Testcontainers)
cd web && npm run lint && npm run typecheck && npm run build
```

## How tenancy works

Every table uses PostgreSQL row-level security, and the API connects as a role that cannot bypass
it. The rules every change follows: [docs/_shared/conventions/tenancy-rls.md](docs/_shared/conventions/tenancy-rls.md).

## Auth

Email sign-up and login with a short-lived JWT and a rotating refresh cookie:
[docs/_shared/conventions/auth.md](docs/_shared/conventions/auth.md).

## API client

The website's types are generated from the API's OpenAPI spec:
[docs/_shared/conventions/api-client.md](docs/_shared/conventions/api-client.md).

## Specs

Requirement IDs in code and tests (FR-xx, NFR-xx) refer to the Wasla SRS. Snapshots of the BRD,
PRD and SRS, the roadmap and the decisions so far are in [docs/_shared/](docs/_shared/plan/roadmap.md).
Work is tracked in the Linear project "Wasla".

## Working on Wasla with an agent

Start at [AGENTS.md](AGENTS.md). Each Linear issue goes through the stages in [CONTEXT.md](CONTEXT.md):
a brief, the build, then a pull request.
