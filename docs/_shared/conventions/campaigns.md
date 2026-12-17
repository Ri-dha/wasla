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
- Scheduled jobs: annotate with `@Scheduled` and `@SchedulerLock` (ShedLock), do the work inside
  `RlsContext.asSystem`, and keep the logic in a method that takes a `Clock` so a test can call it.
  `wasla.jobs.enabled` turns the timers off; it is off in the test profile.

Source: `api/src/main/java/iq/wasla/{campaigns,common/jobs}/`, `V010__campaigns.sql`,
`V011__shedlock.sql`, `web/src/lib/data/api/campaigns.ts`.
