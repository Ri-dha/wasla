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
  then write the `deliverables` and `payments` rows from the locked terms.
- Deliverables: the deal's creator submits (a post link on the deliverable's own platform, an
  optional screenshot) and may submit again until the brand decides; the brand approves, which is
  final, or requests changes with a note, which uses one of the agreed revisions. The deal is in
  review exactly while a deliverable is submitted; the database enforces that and the revision
  count. Lateness is worked out in Asia/Baghdad and never stored. `V022__deliverable_moves.sql`.
- Payments record what the two sides say; no money moves through Wasla. The deal's brand marks a
  payment paid (optional reference and receipt) and may take it back; its creator confirms, or
  reports it not received with a note, which returns it to pending. A confirmed payment never
  changes, for system code too. A payment left at marked paid for
  `wasla.payments.auto-confirm-days` is confirmed by `PaymentAutoConfirmJob`. Overdue is worked out
  from the due date in Asia/Baghdad and never stored. `V023__payment_moves.sql`.
- A deal completes when every deliverable is approved and every payment is confirmed; a closed
  campaign with at least one deal completes when all its deals are completed or cancelled. Only
  the system makes either move (`DealCompletion`, `CampaignCompletion`), in its own transaction
  after the user's move commits.
- Each deal has one message thread. Its two parties read it and write in it while the deal is
  negotiating, active, in review or disputed; once completed or cancelled it is read-only. An admin
  reads it only while the deal is disputed, never writes in it, and each opening is audited. Messages are never changed or deleted. Every move
  on a deal writes a system line through the triggers of `V027__system_lines.sql`: a slice that
  adds a move adds its line there. Unread counts leave out what the viewer's own side caused and
  the opening line.
- Rules for terms: at least one deliverable, a type its platform offers, whole dinars, 0 to 5
  revisions, payments that add up to the price, no past dates (Asia/Baghdad).
- Either side cancels while negotiating. An active deal is not cancelled; it ends through a
  dispute.
- Disputes (THE-23): either side raises one on an active or in-review deal; the side that raised
  it may take it back; an admin settles it as back to work, completed or cancelled, with a note.
  The three moves are made only by `app.raise_dispute`, `app.withdraw_dispute` and
  `app.settle_dispute`, not by `DealStateMachine.canMoveTo`. Each dispute is a row of
  `deal_disputes`; the dispute columns on `deals` describe only the open one.
- While a deal is disputed every terms, deliverable and payment action is refused and the jobs
  skip it; the thread stays open. On return to work the auto-confirm count starts again in full.
- A settlement as completed or cancelled closes each unconfirmed payment as it stands
  (`payments.closed_by_admin_at`): no action, no reminder, left out of owed and overdue totals,
  shown as `pending_closed` or `marked_paid_closed` in the CSV.
- Allowed state moves live in `DealStateMachine` and again in the database guard. A slice that adds
  a move adds it to both, in a new migration.
- Every move writes an audit row: entity `deal` or `contract_terms`.
- Admins read deals and never act on them outside dispute settlement.

Source: `api/src/main/java/iq/wasla/{deals,payments}/`, `V017` to `V020`, `V022` to `V027`, `V033`,
`web/src/lib/data/api/{deals,deliverables,payments,messages}.ts`.
