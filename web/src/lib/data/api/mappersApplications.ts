import type { components } from "@/lib/api/schema";
import type { Application, MyApplicationRow, MyApplications } from "../types";
import { toBrandRef } from "./mappersBrand";

type Schemas = components["schemas"];

export function toApplication(view: Schemas["ApplicationView"]): Application {
  return {
    id: view.id ?? "",
    campaignId: view.campaignId ?? "",
    creatorId: view.creatorId ?? "",
    state: view.state ?? "applied",
    origin: view.origin ?? "application",
    pitch: view.pitch ?? "",
    proposedPrice: view.proposedPrice ?? null,
    createdAt: view.createdAt ?? "",
    decidedAt: view.decidedAt ?? null,
    seenByBrand: view.seenByBrand ?? false,
    dealId: view.dealId ?? null,
  };
}

function toRow(row: Schemas["MyApplicationRow"]): MyApplicationRow {
  const campaign = row.campaign ?? {};
  return {
    application: toApplication(row.application ?? {}),
    campaign: {
      id: campaign.id ?? "",
      title: campaign.title ?? "",
      platforms: campaign.platforms ?? [],
      deliverableTypes: campaign.deliverableTypes ?? [],
      budgetMin: campaign.budgetMin ?? null,
      budgetMax: campaign.budgetMax ?? null,
      applicationDeadline: campaign.applicationDeadline ?? null,
      state: campaign.state ?? "open",
    },
    brand: toBrandRef(row.brand ?? {}),
    // Deals are not built yet (THE-18): the API sends none.
    dealState: null,
  };
}

export function toMyApplications(view: Schemas["MyApplicationsView"]): MyApplications {
  const counts = view.counts ?? {};
  return {
    invitations: (view.invitations ?? []).map(toRow),
    rows: (view.rows ?? []).map(toRow),
    counts: {
      all: counts.all ?? 0,
      waiting: counts.waiting ?? 0,
      shortlisted: counts.shortlisted ?? 0,
      accepted: counts.accepted ?? 0,
      rejected: counts.rejected ?? 0,
      withdrawn: counts.withdrawn ?? 0,
    },
  };
}
