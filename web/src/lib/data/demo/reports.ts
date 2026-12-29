/** Reports, worked out from the demo's rows so every total adds up from what the other pages show. */

import type {
  AdminReport,
  BrandReport,
  BrandReportCampaignRow,
  CampaignReport,
  CreatorReport,
  Deal,
  Deliverable,
  DocumentKind,
  MonthAmount,
  Payment,
  Platform,
  ReportFilter,
  ReportRange,
} from "../types";
import { DEMO_NOW, DEMO_TODAY, addDays, dayOf, daysBetween, hoursBetween, lastMonths, monthOf } from "./clock";
import type { DemoDb } from "./db";
import { VIEW_CURVE } from "./terms";
import { ALL_PLATFORMS, accountsOf, brandRef, creatorRef, isVerified, paymentView } from "./views";

export function resolveRange(filter: ReportFilter = {}): ReportRange {
  const period = filter.period ?? "last_6_months";
  const [year, month] = DEMO_TODAY.split("-").map(Number);
  const monthEnd = new Date(Date.UTC(year, month, 0)).toISOString().slice(0, 10);
  if (period === "this_month") return { period, from: `${DEMO_TODAY.slice(0, 7)}-01`, to: monthEnd };
  if (period === "this_year") return { period, from: `${year}-01-01`, to: `${year}-12-31` };
  if (period === "custom") return { period, from: filter.from ?? `${lastMonths(6)[0]}-01`, to: filter.to ?? monthEnd };
  return { period, from: `${lastMonths(6)[0]}-01`, to: monthEnd };
}

const within = (range: ReportRange, iso: string | null): boolean => !!iso && dayOf(iso) >= range.from && dayOf(iso) <= range.to;

function monthsIn(range: ReportRange): string[] {
  const months: string[] = [];
  let cursor = range.from.slice(0, 7);
  const end = range.to.slice(0, 7);
  while (cursor <= end && months.length < 36) {
    months.push(cursor);
    const [y, m] = cursor.split("-").map(Number);
    cursor = new Date(Date.UTC(y, m, 1)).toISOString().slice(0, 7);
  }
  return months;
}

function byMonth(range: ReportRange, payments: Payment[]): MonthAmount[] {
  return monthsIn(range).map((month) => ({
    month,
    amount: payments.filter((p) => p.confirmedAt && monthOf(p.confirmedAt) === month).reduce((sum, p) => sum + p.amount, 0),
  }));
}

const sum = (values: number[]) => values.reduce((a, b) => a + b, 0);
const percent = (part: number, whole: number) => (whole > 0 ? Math.round((part / whole) * 1000) / 10 : null);
/** Rounded to the nearest 100 dinars. */
const costPerThousand = (spend: number, views: number) => (views > 0 ? Math.round((spend / views) * 10) * 100 : null);

interface PostStats {
  views: number;
  engagement: number | null;
  interactions: number;
}

/** Views of every post; engagement only over posts whose platform shares likes and comments. */
function postStats(posts: Deliverable[]): PostStats {
  const measured = posts.filter((d) => d.metrics);
  const withLikes = measured.filter((d) => d.metrics!.likes !== null);
  const interactions = sum(withLikes.map((d) => (d.metrics!.likes ?? 0) + (d.metrics!.comments ?? 0)));
  return {
    views: sum(measured.map((d) => d.metrics!.views)),
    interactions,
    engagement: percent(interactions, sum(withLikes.map((d) => d.metrics!.views))),
  };
}

const postEngagement = (d: Deliverable) =>
  d.metrics && d.metrics.likes !== null ? percent(d.metrics.likes + (d.metrics.comments ?? 0), d.metrics.views) : null;

const signed = (deal: Deal) => deal.lockedVersion !== null;
const onTimePayment = (p: Payment) => !!p.markedPaidAt && daysBetween(p.dueDate, dayOf(p.markedPaidAt)) <= 0;
const onTimeDelivery = (d: Deliverable) => !!d.submittedAt && daysBetween(d.dueDate, dayOf(d.submittedAt)) <= 0;

// ---------------------------------------------------------------- brand

export function brandReport(db: DemoDb, brandId: string, filter: ReportFilter = {}): BrandReport {
  const range = resolveRange(filter);
  const onPlatform = (d: Deliverable) => !filter.platform || d.platform === filter.platform;
  const deals = db.deals.filter(
    (d) =>
      d.brandId === brandId &&
      signed(d) &&
      (!filter.campaignId || d.campaignId === filter.campaignId) &&
      (!filter.platform || db.deliverables.some((x) => x.dealId === d.id && x.platform === filter.platform)),
  );
  const dealIds = new Set(deals.map((d) => d.id));
  const deliverables = db.deliverables.filter((d) => dealIds.has(d.dealId) && onPlatform(d));
  const approved = deliverables.filter((d) => d.state === "approved" && within(range, d.approvedAt));
  const confirmed = db.payments.filter((p) => dealIds.has(p.dealId) && p.state === "confirmed" && within(range, p.confirmedAt));

  const campaignRow = (rows: Deal[]): Omit<BrandReportCampaignRow, "campaignId" | "title" | "state"> => {
    const ids = new Set(rows.map((d) => d.id));
    const posts = approved.filter((d) => ids.has(d.dealId));
    const stats = postStats(posts);
    const spend = sum(confirmed.filter((p) => ids.has(p.dealId)).map((p) => p.amount));
    return {
      creators: new Set(rows.map((d) => d.creatorId)).size,
      postsApproved: posts.length,
      postsTotal: deliverables.filter((d) => ids.has(d.dealId)).length,
      views: stats.views,
      engagement: stats.engagement,
      spend,
      costPerThousandViews: costPerThousand(spend, stats.views),
    };
  };

  const byCampaign: BrandReportCampaignRow[] = db.campaigns
    .filter((c) => deals.some((d) => d.campaignId === c.id))
    .map((c) => ({ campaignId: c.id, title: c.title, state: c.state, ...campaignRow(deals.filter((d) => d.campaignId === c.id)) }))
    .sort((a, b) => (b.views ?? 0) - (a.views ?? 0) || b.spend - a.spend);
  const totals = campaignRow(deals);

  const byCreator = [...new Set(deals.map((d) => d.creatorId))]
    .map((creatorId) => {
      const mine = deals.filter((d) => d.creatorId === creatorId);
      const ids = new Set(mine.map((d) => d.id));
      const stats = postStats(approved.filter((d) => ids.has(d.dealId)));
      const delivered = deliverables.filter((d) => ids.has(d.dealId) && d.submittedAt);
      return {
        creator: creatorRef(db, db.creators.find((c) => c.id === creatorId)!),
        deals: mine.length,
        views: stats.views,
        engagement: stats.engagement,
        costPerThousandViews: costPerThousand(sum(confirmed.filter((p) => ids.has(p.dealId)).map((p) => p.amount)), stats.views),
        paid: sum(confirmed.filter((p) => ids.has(p.dealId)).map((p) => p.amount)),
        onTime: delivered.filter(onTimeDelivery).length,
        delivered: delivered.length,
        revisionsUsed: sum(mine.map((d) => d.revisionsUsed)),
      };
    })
    .sort((a, b) => b.views - a.views || b.paid - a.paid);

  return {
    range,
    summary: {
      spend: totals.spend,
      paymentsConfirmed: confirmed.length,
      dealsCompleted: deals.filter((d) => d.state === "completed" && within(range, d.completedAt)).length,
      dealsStarted: deals.filter((d) => within(range, d.startedAt)).length,
      views: totals.views,
      postsApproved: totals.postsApproved,
      costPerThousandViews: totals.costPerThousandViews,
      avgEngagement: totals.engagement,
    },
    spendByMonth: byMonth(range, confirmed),
    byCampaign,
    totals,
    byCreator,
  };
}

// ---------------------------------------------------------------- one campaign

export function campaignReport(db: DemoDb, campaignId: string): CampaignReport {
  const campaign = db.campaigns.find((c) => c.id === campaignId)!;
  const deals = db.deals.filter((d) => d.campaignId === campaignId && signed(d));
  const dealIds = new Set(deals.map((d) => d.id));
  const deliverables = db.deliverables.filter((d) => dealIds.has(d.dealId));
  const approved = deliverables.filter((d) => d.state === "approved");
  const payments = db.payments.filter((p) => dealIds.has(p.dealId));
  const stats = postStats(approved);
  const spend = sum(payments.filter((p) => p.state === "confirmed").map((p) => p.amount));
  // Everyone who applied or took up an invitation; unanswered and declined invitations are not applications.
  const applications = db.applications.filter((a) => a.campaignId === campaignId && a.state !== "invited" && a.state !== "declined");
  const creatorOf = (dealId: string) => creatorRef(db, db.creators.find((c) => c.id === deals.find((d) => d.id === dealId)!.creatorId)!);
  const curveTotal = sum(VIEW_CURVE);
  const dueDates = deliverables.map((d) => d.dueDate).sort();
  const starts = deals.map((d) => d.startedAt!).sort();
  const brandWide = brandReport(db, campaign.brandId, { period: "custom", from: "2000-01-01", to: "2100-01-01" });

  return {
    campaign,
    creators: new Set(deals.map((d) => d.creatorId)).size,
    ranFrom: campaign.publishedAt ? dayOf(campaign.publishedAt) : starts[0] ? dayOf(starts[0]) : null,
    ranTo: dueDates[dueDates.length - 1] ?? campaign.contentDueDate,
    summary: {
      spend,
      agreed: sum(deals.map((d) => d.totalPrice)),
      views: stats.views,
      posts: approved.length,
      likesAndComments: stats.interactions,
      engagement: stats.engagement,
      costPerThousandViews: costPerThousand(spend, stats.views),
      brandAvgCostPerThousandViews: brandWide.summary.costPerThousandViews,
    },
    viewsByDay: VIEW_CURVE.map((weight) => Math.round((stats.views * weight) / curveTotal)),
    funnel: {
      applications: applications.length,
      withConnectedAccount: applications.filter((a) => accountsOf(db, a.creatorId).some((x) => x.status === "connected")).length,
      shortlisted: applications.filter((a) => a.state === "shortlisted").length,
      dealsSigned: deals.length,
      postsApproved: approved.length,
    },
    posts: deliverables
      .filter((d) => d.submittedAt)
      .sort((a, b) => a.dealId.localeCompare(b.dealId) || a.submittedAt!.localeCompare(b.submittedAt!))
      .map((d) => ({
        deliverableId: d.id,
        creator: creatorOf(d.dealId),
        title: d.title,
        type: d.type,
        platform: d.platform,
        postedAt: d.submittedAt,
        postUrl: d.postUrl,
        views: d.metrics?.views ?? null,
        likes: d.metrics?.likes ?? null,
        comments: d.metrics?.comments ?? null,
        engagement: postEngagement(d),
        unavailable: null,
      })),
    payments: deals.map((deal) => {
      const mine = payments.filter((p) => p.dealId === deal.id);
      return {
        creator: creatorOf(deal.id),
        agreed: deal.totalPrice,
        confirmed: sum(mine.filter((p) => p.state === "confirmed").map((p) => p.amount)),
        paidOnTime: mine.filter(onTimePayment).length,
        paymentsTotal: mine.length,
      };
    }),
    metricsReadAt: `${DEMO_TODAY}T06:00:00+03:00`,
  };
}

// ---------------------------------------------------------------- creator

export function creatorReport(db: DemoDb, creatorId: string, filter: ReportFilter = {}): CreatorReport {
  const range = resolveRange(filter);
  const deals = db.deals.filter(
    (d) =>
      d.creatorId === creatorId &&
      signed(d) &&
      d.state !== "cancelled" &&
      (!filter.platform || db.deliverables.some((x) => x.dealId === d.id && x.platform === filter.platform)),
  );
  const dealIds = new Set(deals.map((d) => d.id));
  const payments = db.payments.filter((p) => dealIds.has(p.dealId));
  const confirmed = payments.filter((p) => p.state === "confirmed" && within(range, p.confirmedAt));
  const unpaid = payments.filter((p) => p.state !== "confirmed");
  const paid = payments.filter((p) => p.markedPaidAt && within(range, p.markedPaidAt));
  const deliverables = db.deliverables.filter((d) => dealIds.has(d.dealId) && (!filter.platform || d.platform === filter.platform));
  const delivered = deliverables.filter((d) => d.submittedAt && within(range, d.submittedAt));
  const accounts = accountsOf(db, creatorId);
  const averageViews = (platform: Platform) => accounts.find((a) => a.platform === platform && a.status === "connected")?.latest?.avgViews ?? null;

  /** The first day a payment could have been made: deal start, last approval, or its date. */
  const payableFrom = (p: Payment): string => {
    const deal = deals.find((d) => d.id === p.dealId)!;
    if (p.trigger === "on_start") return dayOf(deal.startedAt!);
    if (p.trigger === "after_approval") {
      const approvals = db.deliverables.filter((d) => d.dealId === deal.id && d.approvedAt).map((d) => dayOf(d.approvedAt!)).sort();
      return approvals[approvals.length - 1] ?? p.dueDate;
    }
    return p.dueDate;
  };
  const waits = paid.map((p) => Math.max(daysBetween(payableFrom(p), dayOf(p.markedPaidAt!)), 0));
  const lateness = paid.map((p) => Math.max(daysBetween(p.dueDate, dayOf(p.markedPaidAt!)), 0));

  const brandIds = [...new Set(deals.map((d) => d.brandId))];
  const brandRow = (rows: Deal[]) => {
    const ids = new Set(rows.map((d) => d.id));
    const mine = payments.filter((p) => ids.has(p.dealId));
    const minePaid = mine.filter((p) => p.markedPaidAt);
    return {
      deals: rows.length,
      agreed: sum(rows.map((d) => d.totalPrice)),
      confirmed: sum(mine.filter((p) => p.state === "confirmed").map((p) => p.amount)),
      stillOwed: sum(mine.filter((p) => p.state !== "confirmed").map((p) => p.amount)),
      paidOnTime: minePaid.filter(onTimePayment).length,
      paymentsPaid: minePaid.length,
    };
  };

  return {
    range,
    summary: {
      earned: sum(confirmed.map((p) => p.amount)),
      paymentsConfirmed: confirmed.length,
      stillOwed: sum(unpaid.map((p) => p.amount)),
      overdue: sum(unpaid.filter((p) => paymentView(p).state === "overdue").map((p) => p.amount)),
      dealsCompleted: deals.filter((d) => d.state === "completed").length,
      dealsTotal: deals.length,
      brands: brandIds.length,
      deliveredOnTime: delivered.filter(onTimeDelivery).length,
      delivered: delivered.length,
      avgDaysToBePaid: waits.length ? Math.round(sum(waits) / waits.length) : null,
      avgDaysLate: lateness.length ? Math.round(sum(lateness) / lateness.length) : 0,
    },
    earningsByMonth: byMonth(range, confirmed),
    followers: accounts
      .filter((a) => a.status === "connected" && (!filter.platform || a.platform === filter.platform))
      .map((a) => {
        const history = a.history.filter((point) => point.month >= range.from.slice(0, 7) && point.month <= range.to.slice(0, 7));
        return { platform: a.platform, history, change: history.length ? history[history.length - 1].followers - history[0].followers : 0 };
      }),
    byBrand: brandIds
      .map((id) => ({ brand: brandRef(db, db.brands.find((b) => b.id === id)!), ...brandRow(deals.filter((d) => d.brandId === id)) }))
      .sort((a, b) => b.agreed - a.agreed),
    totals: brandRow(deals),
    posts: delivered
      .sort((a, b) => b.submittedAt!.localeCompare(a.submittedAt!))
      .map((d) => {
        const usual = averageViews(d.platform);
        const deal = deals.find((x) => x.id === d.dealId)!;
        return {
          deliverableId: d.id,
          title: d.title,
          type: d.type,
          platform: d.platform,
          brand: brandRef(db, db.brands.find((b) => b.id === deal.brandId)!),
          postedAt: d.submittedAt,
          views: d.metrics?.views ?? null,
          engagement: postEngagement(d),
          againstAverage: d.metrics && usual ? Math.round((d.metrics.views / usual - 1) * 100) : null,
          platformNotConnected: !accounts.some((a) => a.platform === d.platform && a.status === "connected"),
          unavailable: null,
        };
      }),
  };
}

// ---------------------------------------------------------------- admin

export function adminReport(db: DemoDb, filter: ReportFilter = {}): AdminReport {
  const range = resolveRange(filter);
  const city = filter.cityId;
  const brands = db.brands.filter((b) => !city || b.cityId === city);
  const creators = db.creators.filter((c) => !city || c.cityId === city);
  const brandIds = new Set(brands.map((b) => b.id));
  const creatorIds = new Set(creators.map((c) => c.id));
  const userOk = (userId: string) => db.users.find((u) => u.id === userId)?.status !== "deleted";
  const liveBrands = brands.filter((b) => userOk(b.userId));
  const liveCreators = creators.filter((c) => userOk(c.userId));
  const campaigns = db.campaigns.filter((c) => brandIds.has(c.brandId));
  const published = campaigns.filter((c) => within(range, c.publishedAt));
  const campaignIds = new Set(campaigns.map((c) => c.id));
  const deals = db.deals.filter((d) => (city ? brandIds.has(d.brandId) || creatorIds.has(d.creatorId) : true));
  const dealIds = new Set(deals.map((d) => d.id));
  const paid = db.payments.filter((p) => dealIds.has(p.dealId) && p.markedPaidAt && within(range, p.markedPaidAt));
  const users = db.users.filter(
    (u) => u.status !== "deleted" && ((u.brandId && brandIds.has(u.brandId)) || (u.creatorId && creatorIds.has(u.creatorId))),
  );
  const userIds = new Set(users.map((u) => u.id));
  const documents = db.documents.filter((d) => userIds.has(d.userId));
  const reviewHours = documents
    .filter((d) => d.decidedAt)
    .map((d) => hoursBetween(d.uploadedAt, d.decidedAt!))
    .sort((a, b) => a - b);
  const kinds: DocumentKind[] = ["TRADE_LICENCE", "NATIONAL_ID"];
  const accounts = db.accounts.filter((a) => creatorIds.has(a.creatorId) && a.status === "connected");
  const isStale = (lastSyncedAt: string | null) => !lastSyncedAt || daysBetween(dayOf(lastSyncedAt), DEMO_TODAY) > 7;
  const niches = [...new Set(campaigns.filter((c) => c.state !== "draft").map((c) => c.nicheIds[0]))].filter(Boolean);

  return {
    range,
    summary: {
      signedContracts: deals.filter((d) => signed(d) && within(range, d.startedAt)).length,
      pilotGate: 20,
      activeBrands: liveBrands.filter((b) => campaigns.some((c) => c.brandId === b.id && c.publishedAt)).length,
      brands: liveBrands.length,
      verifiedCreators: liveCreators.filter((c) => isVerified(db, c.id)).length,
      creators: liveCreators.length,
      paymentsTracked: sum(
        db.payments.filter((p) => dealIds.has(p.dealId) && p.state === "confirmed" && within(range, p.confirmedAt)).map((p) => p.amount),
      ),
      paidLatePercent: paid.length ? Math.round((paid.filter((p) => !onTimePayment(p)).length / paid.length) * 100) : 0,
    },
    newAccountsByMonth: monthsIn(range).map((month) => ({ month, count: users.filter((u) => monthOf(u.createdAt) === month).length })),
    funnel: {
      campaignsPublished: published.length,
      applications: db.applications.filter((a) => campaignIds.has(a.campaignId) && a.origin === "application" && within(range, a.createdAt)).length,
      dealsStarted: deals.filter((d) => within(range, d.createdAt)).length,
      termsSigned: deals.filter((d) => signed(d) && within(range, d.startedAt)).length,
      dealsCompleted: deals.filter((d) => d.state === "completed" && within(range, d.completedAt)).length,
    },
    reviews: kinds.map((kind) => {
      const ofKind = documents.filter((d) => d.kind === kind);
      return {
        kind,
        waiting: ofKind.filter((d) => d.decision === "pending").length,
        approved: ofKind.filter((d) => d.decision === "approved").length,
        rejected: ofKind.filter((d) => d.decision === "rejected").length,
      };
    }),
    medianReviewHours: reviewHours.length ? Math.round(reviewHours[Math.floor(reviewHours.length / 2)]) : null,
    platformConnections: ALL_PLATFORMS.map((platform) => {
      const onPlatform = accounts.filter((a) => a.platform === platform);
      const stale = onPlatform.filter((a) => isStale(a.lastSyncedAt));
      return {
        platform,
        connected: onPlatform.length,
        stale: stale.length,
        // An account that was still fresh yesterday and did not sync this morning.
        syncFailuresToday: stale.filter((a) => a.lastSyncedAt && daysBetween(dayOf(a.lastSyncedAt), addDays(dayOf(DEMO_NOW), -1)) === 7).length,
      };
    }),
    byNiche: niches
      .map((nicheId) => {
        const ofNiche = campaigns.filter((c) => c.state !== "draft" && c.nicheIds[0] === nicheId);
        const ids = new Set(ofNiche.map((c) => c.id));
        const nicheDeals = deals.filter((d) => ids.has(d.campaignId));
        return {
          nicheId,
          campaigns: ofNiche.length,
          applications: db.applications.filter((a) => ids.has(a.campaignId) && a.origin === "application").length,
          deals: nicheDeals.length,
          averageDeal: nicheDeals.length ? Math.round(sum(nicheDeals.map((d) => d.totalPrice)) / nicheDeals.length / 1000) * 1000 : null,
          disputes: nicheDeals.filter((d) => d.state === "disputed").length,
        };
      })
      .sort((a, b) => b.campaigns - a.campaigns),
  };
}
