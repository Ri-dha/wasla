---
description: How the website gets typed access to the API
---
# API client

The website's types are generated from the API's OpenAPI spec:

```sh
cd web && npm run api:pull && npm run api:types   # with the API running
```

`api:pull` writes `web/src/lib/api/openapi.json`; `api:types` writes `web/src/lib/api/schema.d.ts`.
Never edit either by hand. Commit both whenever an API change alters a request or response.

Calls go through `web/src/lib/api/client.ts` (openapi-fetch). The API's base URL is fixed at build
time (`API_URL`, used by the `/api/*` rewrite in `web/next.config.ts`).
