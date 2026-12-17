import type { components } from "@/lib/api/schema";
import type { BrandCampaignList, Campaign, CampaignCounts, CampaignDetail, CampaignInput } from "../types";
import { toBrandProfile } from "./mappersBrand";

type Schemas = components["schemas"];

export function toCampaign(view: Schemas["CampaignView"]): Campaign {
  return {
    id: view.id ?? "",
    brandId: view.brandId ?? "",
    title: view.title ?? "",
    summary: view.summary ?? "",
    brief: view.brief ?? "",
    requirements: view.requirements ?? [],
    platforms: view.platforms ?? [],
    deliverableTypes: view.deliverableTypes ?? [],
    budgetMin: view.budgetMin ?? null,
    budgetMax: view.budgetMax ?? null,
    nicheIds: view.nicheIds ?? [],
    targetCountry: view.targetCountry ?? "IQ",
    followerMin: view.followerMin ?? 0,
    applicationDeadline: view.applicationDeadline ?? null,
    contentDueDate: view.contentDueDate ?? null,
    state: view.state ?? "draft",
    createdAt: view.createdAt ?? "",
    publishedAt: view.publishedAt ?? null,
    closedAt: view.closedAt ?? null,
  };
}

export function toCampaignCounts(view: Schemas["CampaignCountsView"] = {}): CampaignCounts {
  return {
    applicants: view.applicants ?? 0,
    newApplicants: view.newApplicants ?? 0,
    newVerifiedApplicants: view.newVerifiedApplicants ?? 0,
    shortlisted: view.shortlisted ?? 0,
    invited: view.invited ?? 0,
    rejected: view.rejected ?? 0,
    deals: view.deals ?? 0,
    dealsInProgress: view.dealsInProgress ?? 0,
  };
}

export function toBrandCampaignList(view: Schemas["BrandCampaignListView"]): BrandCampaignList {
  const counts = view.countsByState ?? {};
  return {
    rows: (view.rows ?? []).map((row) => ({ campaign: toCampaign(row.campaign ?? {}), counts: toCampaignCounts(row.counts) })),
    countsByState: { draft: counts.draft ?? 0, open: counts.open ?? 0, closed: counts.closed ?? 0, completed: counts.completed ?? 0, all: counts.all ?? 0 },
  };
}

/** For the owner and admins. The creator's side (application, eligibility, apply form) comes with THE-15. */
export function toCampaignDetail(view: Schemas["CampaignDetailView"]): CampaignDetail {
  return {
    campaign: toCampaign(view.campaign ?? {}),
    brand: toBrandProfile(view.brand ?? {}),
    counts: view.counts ? toCampaignCounts(view.counts) : null,
    myApplication: null,
    eligible: view.eligible ?? false,
    closesInDays: view.closesInDays ?? null,
    applyAs: null,
  };
}

/** A value the draft has not set is left out; the API reads a missing field as empty. */
export function toCampaignRequest(input: CampaignInput): Schemas["CampaignRequest"] {
  return {
    title: input.title,
    summary: input.summary,
    brief: input.brief,
    requirements: input.requirements ?? [],
    platforms: input.platforms,
    deliverableTypes: input.deliverableTypes,
    budgetMin: input.budgetMin ?? undefined,
    budgetMax: input.budgetMax ?? undefined,
    nicheIds: input.nicheIds,
    targetCountry: input.targetCountry,
    followerMin: input.followerMin,
    applicationDeadline: input.applicationDeadline ?? undefined,
    contentDueDate: input.contentDueDate ?? undefined,
  };
}
