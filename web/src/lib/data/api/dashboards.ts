import { api, authHeaders } from "@/lib/api/client";
import type { components } from "@/lib/api/schema";
import type { DataSource } from "../source";
import type { AttentionItem, AttentionKind, TranslatedText } from "../types";
import { unwrap } from "./errors";
import { toFileRef } from "./mappers";
import { toBrandProfile } from "./mappersBrand";
import { toBrandCampaignRow, toCampaignListing } from "./mappersCampaigns";
import { toCreatorProfileView } from "./mappersCreator";
import { toChange } from "./mappersDeals";
import { toSocialAccountView } from "./mappersSocial";

type Schemas = components["schemas"];

const text = (value: string | null | undefined): TranslatedText | null => (value ? { text: value } : null);

export function toAttention(view: Schemas["AttentionView"]): AttentionItem {
  return {
    id: view.id ?? "",
    kind: (view.kind ?? "") as AttentionKind,
    actorName: view.actorName ?? null,
    actor: text(view.actorName),
    actorImage: view.actorImage ? toFileRef(view.actorImage) : null,
    campaignId: view.campaignId ?? null,
    campaignTitle: view.campaignTitle ?? null,
    campaign: text(view.campaignTitle),
    dealId: view.dealId ?? null,
    paymentId: view.paymentId ?? null,
    deliverableId: view.deliverableId ?? null,
    applicationId: view.applicationId ?? null,
    deliverableTitle: view.deliverableTitle ?? null,
    amount: view.amount ?? null,
    dueDate: view.dueDate ?? null,
    days: view.days ?? null,
    count: view.count ?? null,
    verifiedCount: view.verifiedCount ?? null,
    revisionsLeft: view.revisionsLeft ?? null,
    budgetMin: view.budgetMin ?? null,
    budgetMax: view.budgetMax ?? null,
    changes: (view.changes ?? []).map(toChange),
  };
}

/** The two dashboards (THE-38 N-06, N-07): the API counts everything from live rows on each load. */
export const dashboards: DataSource["dashboards"] = {
  async brand() {
    const view = await unwrap(api.GET("/api/v1/me/dashboard/brand", { headers: authHeaders() }));
    const stats = view.stats ?? {};
    return {
      brand: toBrandProfile(view.brand ?? {}),
      stats: {
        openCampaigns: stats.openCampaigns ?? 0,
        campaignsClosingThisWeek: stats.campaignsClosingThisWeek ?? 0,
        newApplicants: stats.newApplicants ?? 0,
        activeDeals: stats.activeDeals ?? 0,
        dealsWaitingForReview: stats.dealsWaitingForReview ?? 0,
        owed: stats.owed ?? 0,
        overdue: stats.overdue ?? 0,
      },
      attention: (view.attention ?? []).map(toAttention),
      campaigns: (view.campaigns ?? []).map(toBrandCampaignRow),
    };
  },
  async creator() {
    const view = await unwrap(api.GET("/api/v1/me/dashboard/creator", { headers: authHeaders() }));
    const stats = view.stats ?? {};
    return {
      profile: toCreatorProfileView(view.profile ?? {}),
      staleAccounts: (view.staleAccounts ?? []).map(toSocialAccountView),
      stats: {
        applicationsWaiting: stats.applicationsWaiting ?? 0,
        shortlisted: stats.shortlisted ?? 0,
        invitations: stats.invitations ?? 0,
        invitationFrom: stats.invitationFrom ?? null,
        invitationFromBrand: text(stats.invitationFrom),
        activeDeals: stats.activeDeals ?? 0,
        deliverablesDueThisWeek: stats.deliverablesDueThisWeek ?? 0,
        owedToYou: stats.owedToYou ?? 0,
        markedPaidToConfirm: stats.markedPaidToConfirm ?? 0,
      },
      attention: (view.attention ?? []).map(toAttention),
      suggestedCampaigns: (view.suggestedCampaigns ?? []).map(toCampaignListing),
    };
  },
};
