---
title: "THE-16 Brands review applicants: shortlist, accept or reject"
description: "A brand sees who applied to a campaign, reads their pitch, and shortlists, accepts or rejects them"
status: done   # briefed -> approved -> built -> in-review -> done
linear: https://linear.app/thecreatorspace/issue/THE-16
pr: https://github.com/Ri-dha/wasla/pull/45
---
# THE-16 Brands review applicants: shortlist, accept or reject

Fifth backend slice behind the demo pages: the brand's side of applications. The campaign page's applicant tabs move from dummy data to the API, and the applicant counts on the campaign list and campaign page become real.

## Requirements
- PRD C5. See `../../_shared/product/prd.md` § Functional requirements by feature.
- FR-13 a brand shortlists, accepts or rejects an application; FR-03 a brand never reads another brand's applications. See `../../_shared/product/srs.md` § Functional requirements and § Data requirements (access rules and states for `applications`).
- NFR-03 RLS on every table.

## Scope
- In, as tasks from `../../_shared/plan/tasks.md` phase 6, in this order:
  1. AP-09 the applicant list for a campaign's brand: tabs (applicants, shortlist, rejected), search by name, sort by price or newest, paging, and the creator's card on each row
  2. AP-10 shortlist, remove from the shortlist, accept, reject, each with an audit row
  3. Real counts on the brand's campaign list and campaign page (applicants, new since last opened, shortlisted, rejected)
  4. AP-11 the campaign page's applicant tabs and pitch panel on the API
- The brand may keep deciding on applications after the campaign has closed, as the approved design says.
- Out: invitations and the invited tab (THE-17); creating the deal that an accepted application leads to (THE-18); notices to the creator (THE-22); follower and engagement numbers, the platform filter and "verified first" ordering (THE-24 to THE-28: every creator shows as Unverified and those sorts fall back to newest).

## Changes
- Data: `V013` opens the brand's moves on `applications` in the database guard (applied ↔ shortlisted; applied or shortlisted → accepted or rejected) and lets the owning brand mark applications as seen. No new table. Withdrawn applications are not shown to the brand.
- API:
  - `GET /api/v1/me/campaigns/{id}/applications?tab=&text=&sort=&page=` → rows of `{ application, creator }` plus the campaign's counts; opening the list marks its applications as seen.
  - `POST /api/v1/me/applications/{id}/shortlist`, `.../unshortlist`, `.../accept`, `.../reject`: 409 `invalid_state` for a move the state does not allow; 404 `application_not_found` for another brand's.
  - `GET /api/v1/me/campaigns` and `GET /api/v1/campaigns/{id}` return real counts.
  - The creator card on a row uses the creator's profile, photo, niches, city, languages and lowest rate; a creator whose account was suspended after applying is shown as unavailable and cannot be accepted.
- Web: `applications.listForCampaign`, `shortlist`, `removeFromShortlist`, `accept`, `reject` in `web/src/lib/data/api/applications.ts`; the campaign page's tabs, table, pitch panel and decision buttons run in API mode with no redesign.

## Tests
- RLS: another brand cannot read or decide on an application; a brand cannot move an application in ways the guard does not allow (for example rejected back to applied); a creator still cannot accept their own.
- `ApplicantListIT`: each tab, search, each sort, paging, counts, seen marking, withdrawn hidden, another brand gets 404.
- `ApplicationDecisionIT`: every allowed and refused move, deciding after the campaign closed, a suspended creator cannot be accepted, audit rows with the brand as actor.
- Web: mocked-fetch tests per method; by hand in API mode: two creators apply, the brand sees both with their pitches, shortlists one, rejects the other, accepts the shortlisted one, and the creator sees each state on My applications.

## Open questions
None open. Answered by Ridha on 2026-12-20:
- Accept records the decision now. The creator sees Accepted; the brand sees a short note in place of the deal link. THE-18 creates a deal for every application already accepted.
- A rejection is final: the application cannot be brought back and the creator cannot apply to that campaign again. The page asks the brand to confirm first.
- No email in this slice; notices arrive with THE-22. The creator sees each change on My applications.
- Admins read every application and cannot change one.

## Built
Merged into `dev` in pull request 45 (AP-09 to AP-11).

- As briefed, with these differences: the existing `seen_by_brand` flag is used instead of a new column; a creator suspended after applying comes back with no creator card (the row reads "Unavailable creator"), and accepting them answers 409 `creator_unavailable` while rejecting still works; `tab=invited` answers an empty page until THE-17; decisions are refused on a completed campaign; accept returns `dealId: null`.
- Copy changed in all three languages where it was untrue: the apply notice is "Application sent.", the reject dialog says the decision is final, and the pitch hint no longer says accepting creates a deal.
- Checked end to end against the API in Compose on 2026-12-20: who can read the list, new and seen counts, search, every allowed and refused move, a rejected creator applying again, a withdrawn application leaving the list, accepting after the campaign closed, a suspended creator, and the audit rows.
- Left open: in API mode the page still shows the platform filter, the engagement and follower sorts and "verified first", which do nothing until THE-24 to THE-28; invitations (THE-17); deals for accepted applications (THE-18); notices (THE-22).
