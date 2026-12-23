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
  `payments` until THE-20 adds its moves.
- Deliverables: the deal's creator submits (a post link on the deliverable's own platform, an
  optional screenshot) and may submit again until the brand decides; the brand approves, which is
  final, or requests changes with a note, which uses one of the agreed revisions. The deal is in
  review exactly while a deliverable is submitted; the database enforces that and the revision
  count. Lateness is worked out in Asia/Baghdad and never stored. `V022__deliverable_moves.sql`.
- Rules for terms: at least one deliverable, a type its platform offers, whole dinars, 0 to 5
  revisions, payments that add up to the price, no past dates (Asia/Baghdad).
- Either side cancels while negotiating. An active deal is not cancelled; it ends through a
  dispute, which arrives with THE-23 (the columns and state already exist).
- Allowed state moves live in `DealStateMachine` and again in the database guard. A slice that adds
  a move adds it to both, in a new migration.
- Every move writes an audit row: entity `deal` or `contract_terms`.
- Admins read deals and never act on them outside dispute settlement.

Source: `api/src/main/java/iq/wasla/{deals,payments}/`, `V017` to `V020`, `V022`,
`web/src/lib/data/api/{deals,deliverables}.ts`.
