import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { setAccessTokenSource } from "@/lib/api/client";
import { apiSource } from "../apiSource";

const creatorRef = { id: "cr-1", userId: "u-2", displayName: "Ali Eats", photo: null, cityId: "baghdad", nicheIds: ["food"], verified: false, deleted: false };
const brandRef = { id: "b-1", userId: "u-1", name: "Zain Cafe", logo: null, cityId: "", industryId: "", website: "", deleted: false };
const campaign = {
  id: "c-1",
  brandId: "b-1",
  title: "Eid sweets box",
  summary: "Open the box on camera.",
  brief: "Open the box on camera.",
  requirements: [],
  platforms: ["instagram"],
  deliverableTypes: ["reel"],
  budgetMin: 200000,
  budgetMax: 400000,
  nicheIds: ["food"],
  targetCountry: "IQ",
  followerMin: 0,
  applicationDeadline: "2027-01-20",
  contentDueDate: "2027-01-30",
  state: "closed",
  createdAt: "2027-01-01T09:00:00Z",
  publishedAt: "2027-01-02T09:00:00Z",
  closedAt: "2027-01-21T00:10:00Z",
};
const range = { period: "last_6_months", from: "2026-10-01", to: "2027-03-31" };

const fetchMock = vi.fn<(request: Request) => Promise<Response>>();
const json = (status: number, body: unknown) => new Response(JSON.stringify(body), { status, headers: { "Content-Type": status < 400 ? "application/json" : "application/problem+json" } });
const problem = (status: number, code: string) => json(status, { status, code, detail: code });

function sent() {
  const [request] = fetchMock.mock.calls[0];
  const url = new URL(request.url);
  return { method: request.method, path: url.pathname, query: Object.fromEntries(url.searchParams), auth: request.headers.get("Authorization") };
}

const codeOf = (call: Promise<unknown>) => call.then(() => "none", (reason: { code?: string }) => reason.code);

beforeEach(() => {
  vi.stubGlobal("fetch", fetchMock);
  setAccessTokenSource(() => "token-1");
});

afterEach(() => {
  fetchMock.mockReset();
  vi.unstubAllGlobals();
  setAccessTokenSource(null);
});

describe("the brand's report on the API (THE-39 RP-01, FR-03, FR-25)", () => {
  it("sends the filters and maps every number, the ones read from posts included (RP-09)", async () => {
    fetchMock.mockImplementation(async () =>
      json(200, {
        range: { period: "custom", from: "2027-01-01", to: "2027-02-28" },
        summary: { spend: 700001, paymentsConfirmed: 5, dealsCompleted: 2, dealsStarted: 3, postsApproved: 2, views: 40000, costPerThousandViews: 17500, avgEngagement: 6.0 },
        spendByMonth: [{ month: "2027-01", amount: 150000 }, { month: "2027-02", amount: 550001 }],
        byCampaign: [
          { campaignId: "c-1", title: "Eid sweets box", state: "closed", creators: 2, postsApproved: 1, postsTotal: 2, spend: 400001, views: 40000, engagement: 6.0, costPerThousandViews: 10000 },
          { campaignId: "c-2", title: "Unread", state: "open", creators: 1, postsApproved: 1, postsTotal: 1, spend: 300000, views: null, engagement: null, costPerThousandViews: null },
        ],
        totals: { creators: 2, postsApproved: 2, postsTotal: 3, spend: 700001, views: 40000, engagement: 6.0, costPerThousandViews: 17500 },
        byCreator: [{ creator: creatorRef, deals: 2, paid: 500000, onTime: 1, delivered: 1, revisionsUsed: 1, views: 40000, engagement: 6.0, costPerThousandViews: 12500 }],
      }),
    );

    const report = await apiSource.reports.brand({ period: "custom", from: "2027-01-01", to: "2027-02-28", campaignId: "c-1", platform: "tiktok" });

    expect(sent()).toEqual({
      method: "GET",
      path: "/api/v1/me/reports/brand",
      query: { period: "custom", from: "2027-01-01", to: "2027-02-28", campaignId: "c-1", platform: "tiktok" },
      auth: "Bearer token-1",
    });
    expect(report.range).toEqual({ period: "custom", from: "2027-01-01", to: "2027-02-28" });
    expect(report.summary).toEqual({ spend: 700001, paymentsConfirmed: 5, dealsCompleted: 2, dealsStarted: 3, views: 40000, postsApproved: 2, costPerThousandViews: 17500, avgEngagement: 6.0 });
    expect(report.spendByMonth).toEqual([{ month: "2027-01", amount: 150000 }, { month: "2027-02", amount: 550001 }]);
    expect(report.byCampaign).toEqual([
      { campaignId: "c-1", title: "Eid sweets box", state: "closed", creators: 2, postsApproved: 1, postsTotal: 2, views: 40000, engagement: 6.0, spend: 400001, costPerThousandViews: 10000 },
      { campaignId: "c-2", title: "Unread", state: "open", creators: 1, postsApproved: 1, postsTotal: 1, views: null, engagement: null, spend: 300000, costPerThousandViews: null },
    ]);
    expect(report.totals).toEqual({ creators: 2, postsApproved: 2, postsTotal: 3, views: 40000, engagement: 6.0, spend: 700001, costPerThousandViews: 17500 });
    expect(report.byCreator).toHaveLength(1);
    expect(report.byCreator[0]).toMatchObject({ deals: 2, views: 40000, engagement: 6.0, costPerThousandViews: 12500, paid: 500000, onTime: 1, delivered: 1, revisionsUsed: 1 });
    expect(report.byCreator[0].creator).toMatchObject({ id: "cr-1", displayName: "Ali Eats" });
  });

  it("asks for the default period with no query, leaves a named period's days out, and keeps the name of a deleted creator", async () => {
    fetchMock.mockImplementation(async () =>
      json(200, { range, summary: {}, spendByMonth: [], byCampaign: [], totals: {}, byCreator: [{ creator: { ...creatorRef, displayName: "Gone Creator", deleted: true }, deals: 1, paid: 250000, onTime: 1, delivered: 1, revisionsUsed: 0 }] }),
    );

    const report = await apiSource.reports.brand();
    expect(sent().query).toEqual({});
    expect(report.range).toEqual(range);
    expect(report.summary.spend).toBe(0);
    // An answer with no post numbers leaves them null, never 0.
    expect(report.summary).toMatchObject({ views: null, costPerThousandViews: null, avgEngagement: null });
    expect(report.totals).toMatchObject({ views: null, engagement: null, costPerThousandViews: null });
    expect(report.byCreator[0]).toMatchObject({ views: null, engagement: null, costPerThousandViews: null });
    expect(report.byCreator[0].creator.displayName).toBe("Gone Creator");

    fetchMock.mockClear();
    await apiSource.reports.brand({ period: "this_month", from: "2027-01-01", to: "2027-01-31" });
    expect(sent().query).toEqual({ period: "this_month" });
  });

  it("reports a refused range as validation and another role as not_allowed", async () => {
    fetchMock.mockImplementationOnce(async () => problem(400, "validation_failed"));
    expect(await codeOf(apiSource.reports.brand({ period: "custom", from: "2027-02-01", to: "2027-01-01" }))).toBe("validation");
    fetchMock.mockImplementationOnce(async () => new Response(null, { status: 403 }));
    expect(await codeOf(apiSource.reports.brand())).toBe("not_allowed");
  });
});

describe("a campaign's report on the API (THE-39 RP-10)", () => {
  it("maps the campaign, the funnel with its connected applicants, the payments, and each post with its numbers or the reason it has none (RP-10)", async () => {
    fetchMock.mockImplementation(async () =>
      json(200, {
        campaign,
        creators: 2,
        ranFrom: "2027-01-02",
        ranTo: "2027-01-30",
        summary: { spend: 150000, agreed: 500000, posts: 2, views: 3000, likesAndComments: 240, engagement: 8.0, costPerThousandViews: 50000, brandAvgCostPerThousandViews: 25000 },
        viewsByDay: [1000, 800, 600, 0, 0, 0, 0],
        metricsReadAt: "2027-01-18T00:30:00Z",
        funnel: { applications: 5, withConnectedAccount: 3, shortlisted: 1, dealsSigned: 2, postsApproved: 1 },
        posts: [
          { deliverableId: "d-1", creator: creatorRef, title: "1 reel", type: "reel", platform: "instagram", postedAt: "2027-01-14T09:00:00Z", postUrl: "https://www.instagram.com/reel/C8abc/", views: 3000, likes: 200, comments: 40, engagement: 8.0, unavailable: null },
          { deliverableId: "d-3", creator: creatorRef, title: "1 reel", type: "reel", platform: "instagram", postedAt: "2027-01-15T09:00:00Z", postUrl: "https://www.instagram.com/reel/missing/", views: null, likes: null, comments: null, engagement: null, unavailable: "not_found" },
        ],
        payments: [{ creator: creatorRef, agreed: 300000, confirmed: 150000, paidOnTime: 1, paymentsTotal: 2 }],
      }),
    );

    const report = await apiSource.reports.campaign("c-1");

    expect(sent()).toMatchObject({ method: "GET", path: "/api/v1/me/reports/campaigns/c-1", auth: "Bearer token-1" });
    expect(report.campaign).toMatchObject({ id: "c-1", title: "Eid sweets box", state: "closed", platforms: ["instagram"] });
    expect(report).toMatchObject({ creators: 2, ranFrom: "2027-01-02", ranTo: "2027-01-30", viewsByDay: [1000, 800, 600, 0, 0, 0, 0], metricsReadAt: "2027-01-18T00:30:00Z" });
    expect(report.summary).toEqual({ spend: 150000, agreed: 500000, views: 3000, posts: 2, likesAndComments: 240, engagement: 8.0, costPerThousandViews: 50000, brandAvgCostPerThousandViews: 25000 });
    expect(report.funnel).toEqual({ applications: 5, withConnectedAccount: 3, shortlisted: 1, dealsSigned: 2, postsApproved: 1 });
    expect(report.posts[0]).toMatchObject({ deliverableId: "d-1", title: "1 reel", type: "reel", platform: "instagram", postedAt: "2027-01-14T09:00:00Z", postUrl: "https://www.instagram.com/reel/C8abc/", views: 3000, likes: 200, comments: 40, engagement: 8.0, unavailable: null });
    expect(report.posts[1]).toMatchObject({ deliverableId: "d-3", views: null, likes: null, comments: null, engagement: null, unavailable: "not_found" });
    expect(report.payments[0]).toMatchObject({ agreed: 300000, confirmed: 150000, paidOnTime: 1, paymentsTotal: 2 });
    expect(report.payments[0].creator.displayName).toBe("Ali Eats");
  });

  it("leaves every post number null or empty when the API sends none", async () => {
    fetchMock.mockImplementation(async () =>
      json(200, { campaign, creators: 0, summary: { spend: 0, agreed: 0, posts: 0 }, funnel: {}, posts: [{ deliverableId: "d-1", creator: creatorRef, title: "1 reel", type: "reel", platform: "youtube" }], payments: [] }),
    );

    const report = await apiSource.reports.campaign("c-1");

    expect(report.summary).toMatchObject({ views: null, likesAndComments: null, engagement: null, costPerThousandViews: null, brandAvgCostPerThousandViews: null });
    expect(report).toMatchObject({ viewsByDay: [], metricsReadAt: null });
    expect(report.posts[0]).toMatchObject({ views: null, likes: null, comments: null, engagement: null, unavailable: null });
  });

  it("reports someone else's campaign as campaign_not_found", async () => {
    fetchMock.mockImplementation(async () => problem(404, "campaign_not_found"));
    expect(await codeOf(apiSource.reports.campaign("c-9"))).toBe("campaign_not_found");
  });
});

describe("the creator's report on the API (THE-39 RP-02, FR-03, FR-25)", () => {
  it("sends the period and platform and maps every number, the follower growth (THE-24 RP-12) and each post's numbers (RP-11)", async () => {
    fetchMock.mockImplementation(async () =>
      json(200, {
        range,
        summary: { earned: 200001, paymentsConfirmed: 2, stillOwed: 500000, overdue: 250000, dealsCompleted: 1, dealsTotal: 2, brands: 2, deliveredOnTime: 0, delivered: 1, avgDaysToBePaid: 9, avgDaysLate: 5 },
        earningsByMonth: [{ month: "2027-02", amount: 200001 }],
        followers: [{ platform: "tiktok", history: [{ month: "2027-01", followers: 18000 }, { month: "2027-02", followers: 18650 }], change: 650 }],
        byBrand: [{ brand: brandRef, deals: 1, agreed: 200001, confirmed: 200001, stillOwed: 0, paidOnTime: 0, paymentsPaid: 2 }],
        totals: { deals: 2, agreed: 700001, confirmed: 200001, stillOwed: 500000, paidOnTime: 0, paymentsPaid: 2 },
        posts: [
          { deliverableId: "d-2", title: "1 video", type: "video", platform: "tiktok", brand: brandRef, postedAt: "2027-02-18T09:00:00Z", views: 6000, engagement: 6.0, againstAverage: -25, platformNotConnected: false, unavailable: null },
          { deliverableId: "d-4", title: "1 reel", type: "reel", platform: "instagram", brand: brandRef, postedAt: "2027-02-10T09:00:00Z", views: null, engagement: null, againstAverage: null, platformNotConnected: true, unavailable: "no_account" },
          { deliverableId: "d-5", title: "1 video", type: "video", platform: "youtube", brand: brandRef, postedAt: "2027-02-01T09:00:00Z" },
        ],
      }),
    );

    const report = await apiSource.reports.creator({ period: "this_year", platform: "tiktok" });

    expect(sent()).toEqual({ method: "GET", path: "/api/v1/me/reports/creator", query: { period: "this_year", platform: "tiktok" }, auth: "Bearer token-1" });
    expect(report.summary).toEqual({ earned: 200001, paymentsConfirmed: 2, stillOwed: 500000, overdue: 250000, dealsCompleted: 1, dealsTotal: 2, brands: 2, deliveredOnTime: 0, delivered: 1, avgDaysToBePaid: 9, avgDaysLate: 5 });
    expect(report.earningsByMonth).toEqual([{ month: "2027-02", amount: 200001 }]);
    expect(report.followers).toEqual([{ platform: "tiktok", history: [{ month: "2027-01", followers: 18000 }, { month: "2027-02", followers: 18650 }], change: 650 }]);
    expect(report.byBrand[0]).toMatchObject({ deals: 1, agreed: 200001, confirmed: 200001, stillOwed: 0, paidOnTime: 0, paymentsPaid: 2 });
    expect(report.byBrand[0].brand.name).toBe("Zain Cafe");
    expect(report.totals).toEqual({ deals: 2, agreed: 700001, confirmed: 200001, stillOwed: 500000, paidOnTime: 0, paymentsPaid: 2 });
    expect(report.posts[0]).toMatchObject({ deliverableId: "d-2", title: "1 video", type: "video", platform: "tiktok", postedAt: "2027-02-18T09:00:00Z", views: 6000, engagement: 6.0, againstAverage: -25, platformNotConnected: false, unavailable: null });
    expect(report.posts[1]).toMatchObject({ deliverableId: "d-4", views: null, engagement: null, againstAverage: null, platformNotConnected: true, unavailable: "no_account" });
    expect(report.posts[2]).toMatchObject({ deliverableId: "d-5", views: null, engagement: null, againstAverage: null, platformNotConnected: false, unavailable: null });
  });

  it("keeps the average null when nothing was paid, and reports a brand's 403 as not_allowed", async () => {
    fetchMock.mockImplementationOnce(async () => json(200, { range, summary: { avgDaysToBePaid: null }, earningsByMonth: [], byBrand: [], totals: {}, posts: [] }));
    const report = await apiSource.reports.creator();
    expect(sent().query).toEqual({});
    expect(report.summary.avgDaysToBePaid).toBeNull();
    expect(report.summary.avgDaysLate).toBe(0);

    fetchMock.mockImplementationOnce(async () => new Response(null, { status: 403 }));
    expect(await codeOf(apiSource.reports.creator())).toBe("not_allowed");
  });
});

describe("the admin's report on the API (THE-39 RP-06, FR-03)", () => {
  it("sends the period and city and maps every number, the verified creators and the platform connections (THE-24 RP-11)", async () => {
    fetchMock.mockImplementation(async () =>
      json(200, {
        range,
        summary: { signedContracts: 2, pilotGate: 20, activeBrands: 1, brands: 2, verifiedCreators: 1, creators: 3, paymentsTracked: 300000, paidLatePercent: 50 },
        newAccountsByMonth: [{ month: "2027-01", count: 1 }],
        funnel: { campaignsPublished: 2, applications: 4, dealsStarted: 3, termsSigned: 2, dealsCompleted: 1 },
        reviews: [{ kind: "TRADE_LICENCE", waiting: 1, approved: 1, rejected: 0 }, { kind: "NATIONAL_ID", waiting: 0, approved: 0, rejected: 0 }],
        medianReviewHours: 4,
        platformConnections: [{ platform: "instagram", connected: 2, stale: 1, syncFailuresToday: 1 }, { platform: "tiktok", connected: 0, stale: 0, syncFailuresToday: 0 }],
        byNiche: [{ nicheId: "beauty", campaigns: 1, applications: 2, deals: 2, averageDeal: 225000, disputes: 1 }, { nicheId: "food", campaigns: 0, applications: 0, deals: 0, averageDeal: null, disputes: 0 }],
      }),
    );

    const report = await apiSource.reports.admin({ period: "custom", from: "2027-01-01", to: "2027-02-28", cityId: "najaf" });

    expect(sent()).toEqual({ method: "GET", path: "/api/v1/admin/reports", query: { period: "custom", from: "2027-01-01", to: "2027-02-28", cityId: "najaf" }, auth: "Bearer token-1" });
    expect(report.summary).toEqual({ signedContracts: 2, pilotGate: 20, activeBrands: 1, brands: 2, verifiedCreators: 1, creators: 3, paymentsTracked: 300000, paidLatePercent: 50 });
    expect(report.newAccountsByMonth).toEqual([{ month: "2027-01", count: 1 }]);
    expect(report.funnel).toEqual({ campaignsPublished: 2, applications: 4, dealsStarted: 3, termsSigned: 2, dealsCompleted: 1 });
    expect(report.reviews).toEqual([{ kind: "TRADE_LICENCE", waiting: 1, approved: 1, rejected: 0 }, { kind: "NATIONAL_ID", waiting: 0, approved: 0, rejected: 0 }]);
    expect(report.medianReviewHours).toBe(4);
    expect(report.platformConnections).toEqual([
      { platform: "instagram", connected: 2, stale: 1, syncFailuresToday: 1 },
      { platform: "tiktok", connected: 0, stale: 0, syncFailuresToday: 0 },
    ]);
    expect(report.byNiche).toEqual([
      { nicheId: "beauty", campaigns: 1, applications: 2, deals: 2, averageDeal: 225000, disputes: 1 },
      { nicheId: "food", campaigns: 0, applications: 0, deals: 0, averageDeal: null, disputes: 0 },
    ]);
  });

  it("keeps the median null when nothing was reviewed, and reports another role as not_allowed", async () => {
    fetchMock.mockImplementationOnce(async () => json(200, { range, summary: {}, newAccountsByMonth: [], funnel: {}, reviews: [], medianReviewHours: null, byNiche: [] }));
    const bare = await apiSource.reports.admin();
    expect(bare.medianReviewHours).toBeNull();
    expect(bare.summary.verifiedCreators).toBeNull();
    expect(bare.platformConnections).toEqual([]);

    fetchMock.mockImplementationOnce(async () => new Response(null, { status: 403 }));
    expect(await codeOf(apiSource.reports.admin())).toBe("not_allowed");
  });
});
