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

To run everything in containers instead: `docker compose --profile app up -d --build`.

## Tests

```sh
cd api && ./mvnw verify            # unit tests + integration tests (needs Docker for Testcontainers)
cd web && npm run lint && npm run typecheck && npm run build
```

## How tenancy works

The API connects to PostgreSQL as `wasla_app`, a role that owns no tables and cannot bypass
row-level security. Flyway migrates as the owner. At the start of every transaction the API sets
`wasla.user_id`, `wasla.role` and `wasla.system` (see `RlsJpaTransactionManager`), and every table's
policies read them through `app.current_user_id()`, `app.is_admin()` and `app.is_system()`.

- Every new table needs `alter table ... enable row level security` and its policies in the same
  migration, plus a test in `RowLevelSecurityIT` style.
- Code that runs before a user is known (sign-up, login, token refresh, scheduled jobs) uses
  `RlsContext.asSystem(tx, ...)`. Keep that to the accounts module and jobs.

## Auth

- `POST /api/v1/auth/signup` with role `BRAND` or `CREATOR`, `POST /api/v1/auth/login`.
- A 15-minute JWT access token in the response body, kept in memory by the website.
- A 30-day refresh token in an HttpOnly, SameSite=Strict cookie on `/api/v1/auth`, rotated on every
  use. Replaying an old refresh token revokes all of that user's sessions.
- Email verification links expire after 48 hours. Sign-up and login are rate limited.
- The website reaches the API through a Next.js rewrite of `/api/*`, so the cookie is first-party.

## API client

The website's types are generated from the API's OpenAPI spec:

```sh
cd web && npm run api:pull && npm run api:types   # with the API running
```

## Specs

Requirement IDs in code and tests (FR-xx, NFR-xx) refer to the Wasla SRS. Work is tracked in the
Linear project "Wasla".
