import { api, authHeaders } from "@/lib/api/client";
import type { components } from "@/lib/api/schema";
import type { DataSource } from "../source";
import type { DocumentKind, PostUnavailable, ReportFilter, ReportPeriod, ReportRange } from "../types";
import { unwrap } from "./errors";
import { toBrandRef } from "./mappersBrand";
import { toCampaign, toCreatorRef } from "./mappersCampaigns";
import { toFollowerPoint } from "./mappersSocial";

type Schemas = components["schemas"];

const toRange = (view: Schemas["ReportRangeView"] | undefined): ReportRange => ({
  period: (view?.period ?? "last_6_months") as ReportPeriod,
  from: view?.from ?? "",
  to: view?.to ?? "",
});

/** The period, with its two days only for a custom range. */
const periodOf = (filter: ReportFilter) => ({
  period: filter.period,
  from: filter.period === "custom" ? filter.from : undefined,
  to: filter.period === "custom" ? filter.to : undefined,
});

/**
 * The reports (THE-39): the API works every number out from payments, deals, campaigns and
 * accounts, from connected platform accounts the follower growth, the applicants with an account
 * and the platform connections (THE-24), and from each approved post its views, likes and
 * comments. A number read from a post is null where no post has numbers; the pages show those
 * parts only when a platform can be connected (`useCreatorStats`).
 */
export const reports: DataSource["reports"] = {
  async brand(filter = {}) {
    const view = await unwrap(
      api.GET("/api/v1/me/reports/brand", {
        params: { query: { ...periodOf(filter), campaignId: filter.campaignId, platform: filter.platform } },
        headers: authHeaders(),
      }),
    );
    const summary = view.summary ?? {};
    const totals = view.totals ?? {};
    return {
      range: toRange(view.range),
      summary: {
        spend: summary.spend ?? 0,
        paymentsConfirmed: summary.paymentsConfirmed ?? 0,
        dealsCompleted: summary.dealsCompleted ?? 0,
        dealsStarted: summary.dealsStarted ?? 0,
        views: summary.views ?? null,
        postsApproved: summary.postsApproved ?? 0,
        costPerThousandViews: summary.costPerThousandViews ?? null,
        avgEngagement: summary.avgEngagement ?? null,
      },
      spendByMonth: (view.spendByMonth ?? []).map((point) => ({ month: point.month ?? "", amount: point.amount ?? 0 })),
      byCampaign: (view.byCampaign ?? []).map((row) => ({
        campaignId: row.campaignId ?? "",
        title: row.title ?? "",
        state: row.state ?? "open",
        creators: row.creators ?? 0,
        postsApproved: row.postsApproved ?? 0,
        postsTotal: row.postsTotal ?? 0,
        views: row.views ?? null,
        engagement: row.engagement ?? null,
        spend: row.spend ?? 0,
        costPerThousandViews: row.costPerThousandViews ?? null,
      })),
      totals: {
        creators: totals.creators ?? 0,
        postsApproved: totals.postsApproved ?? 0,
        postsTotal: totals.postsTotal ?? 0,
        views: totals.views ?? null,
        engagement: totals.engagement ?? null,
        spend: totals.spend ?? 0,
        costPerThousandViews: totals.costPerThousandViews ?? null,
      },
      byCreator: (view.byCreator ?? []).map((row) => ({
        creator: toCreatorRef(row.creator ?? {}),
        deals: row.deals ?? 0,
        views: row.views ?? null,
        engagement: row.engagement ?? null,
        costPerThousandViews: row.costPerThousandViews ?? null,
        paid: row.paid ?? 0,
        onTime: row.onTime ?? 0,
        delivered: row.delivered ?? 0,
        revisionsUsed: row.revisionsUsed ?? 0,
      })),
    };
  },

  async campaign(campaignId) {
    const view = await unwrap(api.GET("/api/v1/me/reports/campaigns/{id}", { params: { path: { id: campaignId } }, headers: authHeaders() }));
    const summary = view.summary ?? {};
    const funnel = view.funnel ?? {};
    return {
      campaign: toCampaign(view.campaign ?? {}),
      creators: view.creators ?? 0,
      ranFrom: view.ranFrom ?? null,
      ranTo: view.ranTo ?? null,
      summary: {
        spend: summary.spend ?? 0,
        agreed: summary.agreed ?? 0,
        views: summary.views ?? null,
        posts: summary.posts ?? 0,
        likesAndComments: summary.likesAndComments ?? null,
        engagement: summary.engagement ?? null,
        costPerThousandViews: summary.costPerThousandViews ?? null,
        brandAvgCostPerThousandViews: summary.brandAvgCostPerThousandViews ?? null,
      },
      viewsByDay: view.viewsByDay ?? [],
      funnel: {
        applications: funnel.applications ?? 0,
        withConnectedAccount: funnel.withConnectedAccount ?? null,
        shortlisted: funnel.shortlisted ?? 0,
        dealsSigned: funnel.dealsSigned ?? 0,
        postsApproved: funnel.postsApproved ?? 0,
      },
      posts: (view.posts ?? []).map((row) => ({
        deliverableId: row.deliverableId ?? "",
        creator: toCreatorRef(row.creator ?? {}),
        title: row.title ?? "",
        type: row.type ?? "post",
        platform: row.platform ?? "instagram",
        postedAt: row.postedAt ?? null,
        postUrl: row.postUrl ?? null,
        views: row.views ?? null,
        likes: row.likes ?? null,
        comments: row.comments ?? null,
        engagement: row.engagement ?? null,
        unavailable: (row.unavailable ?? null) as PostUnavailable | null,
      })),
      payments: (view.payments ?? []).map((row) => ({
        creator: toCreatorRef(row.creator ?? {}),
        agreed: row.agreed ?? 0,
        confirmed: row.confirmed ?? 0,
        paidOnTime: row.paidOnTime ?? 0,
        paymentsTotal: row.paymentsTotal ?? 0,
      })),
      metricsReadAt: view.metricsReadAt ?? null,
    };
  },

  async creator(filter = {}) {
    const view = await unwrap(
      api.GET("/api/v1/me/reports/creator", {
        params: { query: { ...periodOf(filter), platform: filter.platform } },
        headers: authHeaders(),
      }),
    );
    const summary = view.summary ?? {};
    const totals = view.totals ?? {};
    return {
      range: toRange(view.range),
      summary: {
        earned: summary.earned ?? 0,
        paymentsConfirmed: summary.paymentsConfirmed ?? 0,
        stillOwed: summary.stillOwed ?? 0,
        overdue: summary.overdue ?? 0,
        dealsCompleted: summary.dealsCompleted ?? 0,
        dealsTotal: summary.dealsTotal ?? 0,
        brands: summary.brands ?? 0,
        deliveredOnTime: summary.deliveredOnTime ?? 0,
        delivered: summary.delivered ?? 0,
        avgDaysToBePaid: summary.avgDaysToBePaid ?? null,
        avgDaysLate: summary.avgDaysLate ?? 0,
      },
      earningsByMonth: (view.earningsByMonth ?? []).map((point) => ({ month: point.month ?? "", amount: point.amount ?? 0 })),
      followers: (view.followers ?? []).map((series) => ({
        platform: series.platform ?? "instagram",
        history: (series.history ?? []).map(toFollowerPoint),
        change: series.change ?? 0,
      })),
      byBrand: (view.byBrand ?? []).map((row) => ({
        brand: toBrandRef(row.brand ?? {}),
        deals: row.deals ?? 0,
        agreed: row.agreed ?? 0,
        confirmed: row.confirmed ?? 0,
        stillOwed: row.stillOwed ?? 0,
        paidOnTime: row.paidOnTime ?? 0,
        paymentsPaid: row.paymentsPaid ?? 0,
      })),
      totals: {
        deals: totals.deals ?? 0,
        agreed: totals.agreed ?? 0,
        confirmed: totals.confirmed ?? 0,
        stillOwed: totals.stillOwed ?? 0,
        paidOnTime: totals.paidOnTime ?? 0,
        paymentsPaid: totals.paymentsPaid ?? 0,
      },
      posts: (view.posts ?? []).map((row) => ({
        deliverableId: row.deliverableId ?? "",
        title: row.title ?? "",
        type: row.type ?? "post",
        platform: row.platform ?? "instagram",
        brand: toBrandRef(row.brand ?? {}),
        postedAt: row.postedAt ?? null,
        views: row.views ?? null,
        engagement: row.engagement ?? null,
        againstAverage: row.againstAverage ?? null,
        platformNotConnected: row.platformNotConnected ?? false,
        unavailable: (row.unavailable ?? null) as PostUnavailable | null,
      })),
    };
  },

  async admin(filter = {}) {
    const view = await unwrap(
      api.GET("/api/v1/admin/reports", {
        params: { query: { ...periodOf(filter), cityId: filter.cityId } },
        headers: authHeaders(),
      }),
    );
    const summary = view.summary ?? {};
    const funnel = view.funnel ?? {};
    return {
      range: toRange(view.range),
      summary: {
        signedContracts: summary.signedContracts ?? 0,
        pilotGate: summary.pilotGate ?? 0,
        activeBrands: summary.activeBrands ?? 0,
        brands: summary.brands ?? 0,
        verifiedCreators: summary.verifiedCreators ?? null,
        creators: summary.creators ?? 0,
        paymentsTracked: summary.paymentsTracked ?? 0,
        paidLatePercent: summary.paidLatePercent ?? 0,
      },
      newAccountsByMonth: (view.newAccountsByMonth ?? []).map((point) => ({ month: point.month ?? "", count: point.count ?? 0 })),
      funnel: {
        campaignsPublished: funnel.campaignsPublished ?? 0,
        applications: funnel.applications ?? 0,
        dealsStarted: funnel.dealsStarted ?? 0,
        termsSigned: funnel.termsSigned ?? 0,
        dealsCompleted: funnel.dealsCompleted ?? 0,
      },
      reviews: (view.reviews ?? []).map((row) => ({
        kind: (row.kind ?? "TRADE_LICENCE") as DocumentKind,
        waiting: row.waiting ?? 0,
        approved: row.approved ?? 0,
        rejected: row.rejected ?? 0,
      })),
      medianReviewHours: view.medianReviewHours ?? null,
      platformConnections: (view.platformConnections ?? []).map((row) => ({
        platform: row.platform ?? "instagram",
        connected: row.connected ?? 0,
        stale: row.stale ?? 0,
        syncFailuresToday: row.syncFailuresToday ?? 0,
      })),
      byNiche: (view.byNiche ?? []).map((row) => ({
        nicheId: row.nicheId ?? "",
        campaigns: row.campaigns ?? 0,
        applications: row.applications ?? 0,
        deals: row.deals ?? 0,
        averageDeal: row.averageDeal ?? null,
        disputes: row.disputes ?? 0,
      })),
    };
  },
};
