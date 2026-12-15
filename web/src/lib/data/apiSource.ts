import { DataError, type DataSource } from "./source";

/**
 * The real-API source, not built yet: every method rejects with `DataError("not_implemented")`.
 * Sign-up, login, logout, refresh, email verification and `/me` already have API endpoints; those
 * stay with `AuthProvider` and are deliberately not repeated here. Replace the groups below with
 * calls through `@/lib/api/client` as each endpoint ships.
 */
const notImplemented = new Proxy(
  {},
  {
    get: () => () => Promise.reject(new DataError("not_implemented")),
  },
);

export const apiSource = new Proxy(
  {},
  {
    get: () => notImplemented,
  },
) as DataSource;
