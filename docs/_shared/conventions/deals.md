---
description: "How a deal is opened, negotiated, locked and read; what later slices add"
---
# Deals and contract terms

- A deal belongs to one brand profile and one creator profile and comes from one application
  (unique). It opens in the same transaction as the acceptance, through `campaigns.DealOpener`,
  with version 1 of the terms. Only the two parties and admins read it; anyone else gets 404.
- Terms are versions in `contract_terms`, deliverables and payments as JSON. An edit inserts the
  next version, accepted by its editor; nothing in a version changes afterwards except each side
  setting its own acceptance once. A locked version never changes, for system code too.
- When both sides have accepted the newest version it locks and the deal becomes active; triggers
  then write the `deliverables` and `payments` rows from the locked terms. Only the system writes
  those tables until THE-19 and THE-20 add their moves.
- Rules for terms: at least one deliverable, a type its platform offers, whole dinars, 0 to 5
  revisions, payments that add up to the price, no past dates (Asia/Baghdad).
- Either side cancels while negotiating. An active deal is not cancelled; it ends through a
  dispute, which arrives with THE-23 (the columns and state already exist).
- Allowed state moves live in `DealStateMachine` and again in the database guard. A slice that adds
  a move adds it to both, in a new migration.
- Every move writes an audit row: entity `deal` or `contract_terms`.
- Admins read deals and never act on them outside dispute settlement.

Source: `api/src/main/java/iq/wasla/{deals,payments}/`, `V017` to `V020`,
`web/src/lib/data/api/deals.ts`.
