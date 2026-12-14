---
description: How row-level security keeps each brand and creator to their own rows
---
# Tenancy and row-level security

The API connects to PostgreSQL as `wasla_app`, a role that owns no tables and cannot bypass
row-level security. Flyway migrates as the owner. At the start of every transaction the API sets
`wasla.user_id`, `wasla.role` and `wasla.system` (see `RlsJpaTransactionManager`), and every table's
policies read them through `app.current_user_id()`, `app.is_admin()` and `app.is_system()`.

- Every new table needs `alter table ... enable row level security` and its policies in the same
  migration, plus a test in `RowLevelSecurityIT` style.
- Code that runs before a user is known (sign-up, login, token refresh, scheduled jobs) uses
  `RlsContext.asSystem(tx, ...)`. Keep that to the accounts module and jobs.

Source: `api/src/main/java/iq/wasla/common/rls/`, `api/src/main/resources/db/migration/V001__accounts_and_rls.sql`, `infra/postgres/init/01-app-role.sh`.
