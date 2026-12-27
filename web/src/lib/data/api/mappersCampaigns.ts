import type { components } from "@/lib/api/schema";
import { deletedName } from "@/i18n/deletedAccount";
import type { BrandCampaignList, BrandCampaignRow, Campaign, CampaignCounts, CampaignDetail, CampaignInput, CampaignListing, CreatorRef, DataErrorCode, Page } from "../types";
import { API_CODE_TO_DATA_CODE } from "./errors";
import { toFileRef } from "./mappers";
import { toApplication } from "./mappersApplications";
import { toBrandProfile, toBrandRef } from "./mappersBrand";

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
    ...(view.closingNote ? { closingNote: view.closingNote } : {}),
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

export function toBrandCampaignRow(row: Schemas["BrandCampaignRowView"]): BrandCampaignRow {
  return { campaign: toCampaign(row.campaign ?? {}), counts: toCampaignCounts(row.counts) };
}

export function toBrandCampaignList(view: Schemas["BrandCampaignListView"]): BrandCampaignList {
  const counts = view.countsByState ?? {};
  return {
    rows: (view.rows ?? []).map(toBrandCampaignRow),
    countsByState: { draft: counts.draft ?? 0, open: counts.open ?? 0, closed: counts.closed ?? 0, completed: counts.completed ?? 0, all: counts.all ?? 0 },
  };
}

export function toCreatorRef(view: Schemas["CreatorRefView"]): CreatorRef {
  return {
    id: view.id ?? "",
    userId: view.userId ?? "",
    displayName: view.displayName ?? "",
    photo: view.photo ? toFileRef(view.photo) : null,
    cityId: view.cityId ?? "",
    nicheIds: view.nicheIds ?? [],
    verified: view.verified ?? false,
    ...(view.deleted && !view.displayName ? deletedName("displayName") : {}),
  };
}

export function toCampaignListing(view: Schemas["CampaignListingView"]): CampaignListing {
  const mine = view.myApplication;
  return {
    campaign: toCampaign(view.campaign ?? {}),
    brand: toBrandRef(view.brand ?? {}),
    myApplication: mine ? { id: mine.id ?? "", state: mine.state ?? "applied", dealId: mine.dealId ?? null } : null,
    eligible: view.eligible ?? true,
    closesInDays: view.closesInDays ?? null,
  };
}

export function toCampaignPage(page: Schemas["CampaignPage"]): Page<CampaignListing> {
  return {
    items: (page.items ?? []).map(toCampaignListing),
    total: page.total ?? 0,
    page: page.page ?? 1,
    pageSize: page.pageSize ?? 0,
    pageCount: page.pageCount ?? 0,
  };
}

/** `counts` is for the owner and admins; the application and `applyAs` are for a viewing creator. */
export function toCampaignDetail(view: Schemas["CampaignDetailView"]): CampaignDetail {
  const applyAs = view.applyAs;
  const blockedBy = applyAs?.blockedBy;
  return {
    campaign: toCampaign(view.campaign ?? {}),
    brand: toBrandProfile(view.brand ?? {}),
    counts: view.counts ? toCampaignCounts(view.counts) : null,
    myApplication: view.myApplication ? toApplication(view.myApplication) : null,
    eligible: view.eligible ?? false,
    closesInDays: view.closesInDays ?? null,
    applyAs: applyAs
      ? {
          creator: toCreatorRef(applyAs.creator ?? {}),
          stats: (applyAs.stats ?? []).map((stat) => ({ platform: stat.platform ?? "instagram", followers: stat.followers ?? 0, engagementRate: stat.engagementRate ?? 0 })),
          suggestedRate: applyAs.suggestedRate
            ? { platform: applyAs.suggestedRate.platform ?? "instagram", format: applyAs.suggestedRate.format ?? "post", price: applyAs.suggestedRate.price ?? 0 }
            : null,
          blockedBy: blockedBy ? (API_CODE_TO_DATA_CODE[blockedBy] ?? (blockedBy as DataErrorCode)) : null,
        }
      : null,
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
