import type { components } from "@/lib/api/schema";
import type { ApplicantList, ApplicantRow, CreatorCard } from "../types";
import { toFileRef } from "./mappers";
import { toApplication } from "./mappersApplications";
import { toCampaignCounts } from "./mappersCampaigns";

type Schemas = components["schemas"];

function toCreatorCard(view: Schemas["CreatorCardView"]): CreatorCard {
  const rate = view.startingRate;
  return {
    id: view.id ?? "",
    displayName: view.displayName ?? "",
    publicHandle: view.publicHandle ?? null,
    photo: view.photo ? toFileRef(view.photo) : null,
    nicheIds: view.nicheIds ?? [],
    cityId: view.cityId ?? "",
    country: view.country ?? "IQ",
    languageIds: view.languageIds ?? [],
    // Connected accounts and their stats are not built yet (THE-24): every creator is unverified.
    verified: false,
    accounts: [],
    primary: null,
    startingRate: rate ? { platform: rate.platform ?? "instagram", format: rate.format ?? "post", price: rate.price ?? 0 } : null,
    // Saved creators and invitations are not built yet (THE-17).
    saved: false,
    invitedCampaignIds: [],
    joinedAt: view.joinedAt ?? "",
  };
}

function toApplicantRow(row: Schemas["ApplicantRowView"]): ApplicantRow {
  const application = toApplication(row.application ?? {});
  // No card: the creator's account stopped being active after they applied.
  if (!row.creator) return { application, creator: toCreatorCard({ id: application.creatorId }), unavailable: true };
  return { application, creator: toCreatorCard(row.creator) };
}

export function toApplicantList(view: Schemas["ApplicantListView"]): ApplicantList {
  return {
    items: (view.items ?? []).map(toApplicantRow),
    total: view.total ?? 0,
    page: view.page ?? 1,
    pageSize: view.pageSize ?? 5,
    pageCount: view.pageCount ?? 1,
    counts: toCampaignCounts(view.counts),
  };
}
