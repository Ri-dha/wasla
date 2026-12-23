---
description: Campaign states, who can see and change a campaign, and how scheduled jobs run
---
# Campaigns and scheduled jobs

- States move only draft → open → closed → completed. Perform a move through
  `CampaignStateMachine`, which writes the audit row; the database refuses any other move.
- Publishing calls `AccountGate.requireVerifiedAndApproved` and needs every PRD C1 field. A brand
  profile does not have to be filled in.
- An open campaign: only its text may change and its two dates may only move later. Budget,
  platforms, deliverable types, niches, target country and follower minimum are locked. A closed
  campaign cannot be edited.
- The application deadline is a date; creators can apply through the end of that day in
  Asia/Baghdad. Compare dates in that zone, never in UTC.
- Visibility: the owning brand sees its campaigns in any state; others see a campaign only when it
  is open and its brand's account is active and approved; admins see all.
- A deliverable type must be one its platform offers (`Platform.formats()`), the same rule rate
  cards use.
- Applications: one row per campaign and creator. A creator applies behind the same gate, may
  withdraw from applied or shortlisted, and may apply again while the campaign is open, which
  reuses the row (`applied_at` moves). The database enforces which state moves each actor may make.
  A creator keeps reading a campaign they applied to after it closes (`app.has_application_on`).
- A campaign's follower minimum is shown but not enforced until follower counts exist; the seam is
  `ApplicationService.ELIGIBLE`. Any whole positive price is accepted.
- A campaign becomes completed only through `CampaignCompletion` (see [deals](deals.md)); the
  database refuses the move from anyone but the system.
- Scheduled jobs: annotate with `@Scheduled` and `@SchedulerLock` (ShedLock), do the work inside
  `RlsContext.asSystem`, and keep the logic in a method that takes a `Clock` so a test can call it.
  `wasla.jobs.enabled` turns the timers off; it is off in the test profile.
- Reviewing applicants: the campaign's brand moves an application applied ↔ shortlisted, and
  applied or shortlisted → accepted or rejected, while the campaign is open or closed. A rejection
  is final and blocks applying again. Accepting opens a deal (see
  [deals](deals.md)). Withdrawn applications are hidden from the brand. Opening the list marks applications
  seen. Admins read applications and never change them. The guard in
  `V013__brand_reviews_applications.sql` enforces the moves per actor.
- Invitations: the brand of an open campaign, behind the publishing gate, invites a creator it can
  see; any existing row for that campaign and creator refuses it, so a brand never invites twice.
  Only the invited creator answers: accept (a price, or the campaign's lower budget) while the
  campaign is open, or decline. A declined creator may still apply, which reuses the row. A brand
  sends at most `wasla.invitations.per-day` invitations a day (20). `V016__invitations.sql`.

Source: `api/src/main/java/iq/wasla/{campaigns,common/jobs}/`, `V010__campaigns.sql`,
`V011__shedlock.sql`, `V012__applications.sql`, `V013__brand_reviews_applications.sql`, `web/src/lib/data/api/{campaigns,applications}.ts`.
