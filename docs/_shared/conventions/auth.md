---
description: Sign-up, login, tokens and cookies as built
---
# Auth

- `POST /api/v1/auth/signup` with role `BRAND` or `CREATOR`, `POST /api/v1/auth/login`.
- A 15-minute JWT access token in the response body, kept in memory by the website.
- A 30-day refresh token in an HttpOnly, SameSite=Strict cookie on `/api/v1/auth`, rotated on every
  use. Replaying an old refresh token revokes all of that user's sessions.
- Email verification links expire after 48 hours. Sign-up and login are rate limited.
- The website reaches the API through a Next.js rewrite of `/api/*`, so the cookie is first-party.
- The dev profile does not send email: the verification link is printed in the API's console.
  The prod profile never logs the link; until a real sender exists it only logs that the email
  was skipped (`UnsentAccountMailer`).
- The prod profile refuses to start with a missing secret or a dev default for the JWT secret or
  the database passwords (`ProdSecretsGuard`).

Not built yet (rest of THE-10): Google sign-in, password reset, a real mail sender.

Source: `api/src/main/java/iq/wasla/accounts/`, `web/src/lib/auth/AuthProvider.tsx`.
