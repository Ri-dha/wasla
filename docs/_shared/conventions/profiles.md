---
description: Brand and creator profiles as built, who can see them, and the shared pieces later features reuse
---
# Profiles and reference data

- Reference lists (`niches`, `industries`, `cities`, `languages`) are tables with text ids and a
  label in three languages, served by the public `GET /api/v1/reference`. Validate an id with
  `ReferenceData.requireNiche` and its siblings; they answer `validation_failed` naming the field.
- A profile row is created with the account: add a component implementing `AccountCreatedHook`; it
  runs inside the sign-up transaction. Do not edit `AuthService` for this.
- Brand profiles: any signed-in user reads, the owner writes. A suspended brand is hidden from
  non-admins by the service.
- Creator profiles and rate cards: the owner and admins always read; anyone else only when the
  account is active and approved (`app.is_visible_account(user_id)` in the policies). Use the same
  function for any later table that should follow a creator's visibility.
- The public creator page reads `GET /api/v1/public/creators/{handle}` with no token. The handle is
  generated once (`app.new_creator_handle`) and cannot change. The link is on by default and works
  once the account is approved.
- Money on a rate card is whole dinars in a bigint. One rate per platform and format.
- Repository finder methods called outside a transaction get no row-level-security context and
  return nothing: call them inside a transaction.

Source: `api/src/main/java/iq/wasla/{profiles,reference}/`, `V006` to `V009`,
`web/src/lib/data/api/{profilesBrand,profilesCreator,reference}.ts`.
