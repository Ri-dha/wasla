---
description: Sign-up, login, tokens, cookies, password reset and email as built
---
# Auth

- `POST /api/v1/auth/signup` is `multipart/form-data`: a JSON part `account` (role `BRAND` or
  `CREATOR`) and a required file part `document` (trade licence for a brand, ID for a creator).
  `POST /api/v1/auth/login`.
- Account review: every account has `reviewStatus` (`pending`, `approved`, `rejected`), returned by
  `/api/v1/me`. An admin approves or rejects the document under `/api/v1/admin/users`. Code that
  publishes or applies calls `AccountGate.requireVerifiedAndApproved`. Suspending blocks login and
  refresh at once; an access token already issued works until it expires.
- The first admin is created at start-up from `WASLA_ADMIN_EMAIL` and sets a password through
  forgot-password.
- A 15-minute JWT access token in the response body, kept in memory by the website.
- A 30-day refresh token in an HttpOnly, SameSite=Strict cookie on `/api/v1/auth`, rotated on every
  use. The token row is locked during rotation. Replaying an old refresh token revokes all of that
  user's sessions; there is no grace period, so the website serialises its refresh calls.
- Email verification links expire after 48 hours.
- Password reset: `POST /api/v1/auth/forgot-password` always answers 202, whether or not the email
  has an account. `POST /api/v1/auth/reset-password` takes the emailed token (valid 1 hour, single
  use), sets the password and revokes every refresh token of that user.
- Rate limits (in memory, per API instance): sign-up and login per client address and per email;
  forgot-password 10 an hour per address and 3 an hour per email; reset-password 10 per 15 minutes
  per address.
- Client address: `ClientAddressResolver` reads `X-Forwarded-For` only when the direct peer is in
  `wasla.security.trusted-proxies` (`WASLA_TRUSTED_PROXIES`). The outermost reverse proxy must
  overwrite or append that header. `forward-headers-strategy` is `none` in prod;
  `TrustedForwardedHeaderFilter` applies forwarded scheme and host from trusted proxies only.
- The website reaches the API through a Next.js rewrite of `/api/*`, so the cookie is first-party.
- Email: `TemplatedAccountMailer` renders text and HTML in the user's language and hands them to an
  `EmailSender` on a background executor. `wasla.mail.provider` is `log` in dev and test (the link
  is printed in the API's console), `resend` in prod when `WASLA_RESEND_API_KEY` and
  `WASLA_MAIL_FROM` are set, otherwise `none`. Prod never logs an email body.
- The prod profile refuses to start with a missing secret or a dev default for the JWT secret or
  the database passwords (`ProdSecretsGuard`).
- State changes that matter are recorded with `AuditLogService.record(...)` inside the caller's
  transaction.

Not built yet (rest of THE-10): Google sign-in (A-10), server error messages by code (A-09).

Source: `api/src/main/java/iq/wasla/{accounts,admin}/`, `api/src/main/java/iq/wasla/common/{mail,web,audit,security}/`,
`web/src/lib/auth/AuthProvider.tsx`.
