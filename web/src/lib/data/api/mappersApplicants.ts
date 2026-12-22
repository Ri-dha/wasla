import type { components } from "@/lib/api/schema";
import type { ApplicantList, ApplicantRow } from "../types";
import { toApplication } from "./mappersApplications";
import { toCampaignCounts } from "./mappersCampaigns";
import { toCreatorCard } from "./mappersCreator";

type Schemas = components["schemas"];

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
