---
title: "THE-10 Auth: sign-up, roles and email verification"
description: "Brands and creators sign up, verify email and stay signed in safely"
status: done   # briefed -> approved -> built -> in-review -> done
linear: https://linear.app/thecreatorspace/issue/THE-10
pr: https://github.com/Ri-dha/wasla/pull/1
---
# THE-10 Auth: sign-up, roles and email verification

Brands and creators can sign up with email and password, verify their email, and stay signed in. Built with the repo scaffold (THE-7, THE-8, THE-9, THE-12) in PR 1, before this workspace existed, so this record was written after the fact.

## Requirements
- FR-01 sign up as Brand or Creator (email and password part only). See `../../_shared/product/srs.md` § Functional requirements.
- FR-02 email verification before publishing or applying.
- FR-03 role-restricted access, enforced by row-level security.
- NFR-03 RLS on every table; NFR-05 sign-in rate limits.

## Scope
- In: sign-up, login, refresh-token rotation, logout, email verification link, rate limits, sign-in pages in three languages.
- Out (still THE-10): Google sign-in, password reset, a real mail sender (Resend). These are tasks A-01 to A-10 in `../../_shared/plan/tasks.md`; they get a new brief, and THE-10 stays In Progress in Linear until they ship.

## Changes
- Data: `V001__accounts_and_rls.sql` (users, refresh and verification tokens, RLS helpers and policies)
- API: `/api/v1/auth/{signup,login,refresh,logout,verify-email,resend-verification}`, `/api/v1/me`
- Web: `web/src/app/[lang]/{signup,login,verify-email,dashboard}`

## Tests
- `AuthFlowIT`: sign-up, login, rotation, reuse revokes all, verification once, rate limits
- `RowLevelSecurityIT`: the app role cannot bypass RLS or read other users' rows
- `RateLimiterTest`

## Open questions
- None for this slice. The Google sign-in remainder needs THE-5 (Google Cloud OAuth) first.

## Built
See [../../_shared/conventions/auth.md](../../_shared/conventions/auth.md) for the behaviour as built.
