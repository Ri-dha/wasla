import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { setAccessTokenSource } from "@/lib/api/client";
import { deletedAccountName } from "@/i18n/deletedAccount";
import { textOf } from "../text";
import { apiSource } from "../apiSource";
import { toBrandRef } from "./mappersBrand";
import { toCreatorRef } from "./mappersCampaigns";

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
  state: "open",
  createdAt: "2027-01-01T09:00:00Z",
  publishedAt: "2027-01-02T09:00:00Z",
  closedAt: null,
};
const blank = {
  actorName: null,
  actorImage: null,
  campaignId: null,
  campaignTitle: null,
  dealId: null,
  paymentId: null,
  deliverableId: null,
  applicationId: null,
  deliverableTitle: null,
  amount: null,
  dueDate: null,
  days: null,
  count: null,
  verifiedCount: null,
  revisionsLeft: null,
  budgetMin: null,
  budgetMax: null,
  changes: [],
};
const brandProfile = { id: "b-1", userId: "u-1", name: "Zain Cafe", contactName: "", logo: null, website: "", industryId: "", country: "IQ", cityId: "", description: "", createdAt: "2026-11-01T09:00:00Z", deleted: false };

const fetchMock = vi.fn<(request: Request) => Promise<Response>>();
const json = (status: number, body: unknown) => new Response(JSON.stringify(body), { status, headers: { "Content-Type": status < 400 ? "application/json" : "application/problem+json" } });

async function sent() {
  const [request] = fetchMock.mock.calls[0];
  const url = new URL(request.url);
  return { method: request.method, path: url.pathname + url.search, auth: request.headers.get("Authorization") };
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

describe("the brand's dashboard on the API (THE-38 N-06, FR-03)", () => {
  it("maps the numbers, each attention row and the newest campaigns", async () => {
    fetchMock.mockImplementation(async () =>
      json(200, {
        brand: brandProfile,
        stats: { openCampaigns: 4, campaignsClosingThisWeek: 3, newApplicants: 1, activeDeals: 2, dealsWaitingForReview: 1, owed: 375000, overdue: 125000 },
        attention: [
          { ...blank, id: "review_deliverable-d-9", kind: "review_deliverable", actorName: "Ali Eats", actorImage: { id: "f-1", name: "ali.png", contentType: "image/png", size: 10, url: "/api/v1/public/files/f-1" }, campaignId: "c-1", campaignTitle: "Eid sweets box", dealId: "deal-1", deliverableId: "d-9", deliverableTitle: "1 reel", dueDate: "2027-01-30", revisionsLeft: 1 },
          { ...blank, id: "payment_overdue-p-1", kind: "payment_overdue", actorName: "Sara Travels", campaignId: "c-2", campaignTitle: "Second", dealId: "deal-2", paymentId: "p-1", amount: 125000, dueDate: "2027-01-08", days: 2 },
          { ...blank, id: "terms_changed-t-2", kind: "terms_changed", actorName: "Noor Style", campaignId: "c-3", campaignTitle: "Third", dealId: "deal-3", changes: [{ field: "price", from: "250000", to: "300000", subject: null }] },
          { ...blank, id: "new_applicants-c-1", kind: "new_applicants", campaignId: "c-1", campaignTitle: "Eid sweets box", dueDate: "2027-01-20", days: 10, count: 2, verifiedCount: 0 },
        ],
        campaigns: [{ campaign, counts: { applicants: 3, newApplicants: 2, newVerifiedApplicants: 0, shortlisted: 0, invited: 0, rejected: 0, deals: 1, dealsInProgress: 1 } }],
      }),
    );

    const dashboard = await apiSource.dashboards.brand();

    expect(await sent()).toEqual({ method: "GET", path: "/api/v1/me/dashboard/brand", auth: "Bearer token-1" });
    expect(dashboard.brand).toMatchObject({ id: "b-1", name: "Zain Cafe" });
    expect(dashboard.stats).toEqual({ openCampaigns: 4, campaignsClosingThisWeek: 3, newApplicants: 1, activeDeals: 2, dealsWaitingForReview: 1, owed: 375000, overdue: 125000 });
    expect(dashboard.attention.map((item) => item.kind)).toEqual(["review_deliverable", "payment_overdue", "terms_changed", "new_applicants"]);
    expect(dashboard.attention[0]).toMatchObject({
      id: "review_deliverable-d-9",
      actorName: "Ali Eats",
      actor: { text: "Ali Eats" },
      actorImage: { id: "f-1", url: "/api/v1/public/files/f-1" },
      campaign: { text: "Eid sweets box" },
      dealId: "deal-1",
      deliverableId: "d-9",
      deliverableTitle: "1 reel",
      revisionsLeft: 1,
      changes: [],
    });
    expect(dashboard.attention[1]).toMatchObject({ paymentId: "p-1", amount: 125000, days: 2, dueDate: "2027-01-08" });
    // The page shows the price as a number; the API sends both sides of a change as text.
    expect(dashboard.attention[2].changes).toEqual([{ field: "price", from: 250000, to: 300000 }]);
    expect(dashboard.attention[3]).toMatchObject({ actor: null, actorName: null, count: 2, verifiedCount: 0, campaignId: "c-1" });
    expect(dashboard.campaigns).toHaveLength(1);
    expect(dashboard.campaigns[0]).toMatchObject({ campaign: { id: "c-1", state: "open" }, counts: { applicants: 3, newApplicants: 2, dealsInProgress: 1 } });
  });

  it("passes a refusal on: a creator asking for the brand's dashboard is not_allowed", async () => {
    fetchMock.mockImplementation(async () => new Response(null, { status: 403 }));
    expect(await codeOf(apiSource.dashboards.brand())).toBe("not_allowed");
  });
});

describe("the creator's dashboard on the API (THE-38 N-07, FR-03)", () => {
  it("maps the numbers, the attention rows, the suggested campaigns and the stale accounts (THE-24, FR-06)", async () => {
    fetchMock.mockImplementation(async () =>
      json(200, {
        profile: {
          profile: { id: "p-1", userId: "u-2", displayName: "Ali Eats", personName: null, photo: null, bio: "", nicheIds: ["food"], country: "IQ", cityId: null, languageIds: ["ar"], publicHandle: "ali-eats", publicProfileEnabled: true, createdAt: "2026-11-01T09:00:00Z" },
          accounts: [],
          rateCards: [],
          verified: false,
          completeness: { percent: 40, missing: ["photo"], platformsWithoutRate: [] },
          viewer: null,
        },
        staleAccounts: [{ id: "acct-1", creatorId: "p-1", platform: "tiktok", handle: "@ali.eats", status: "connected", connectedAt: "2027-01-02T09:00:00Z", lastSyncedAt: "2027-02-18T03:30:00Z", latest: null, history: [], ageDays: 11, stale: true }],
        stats: { applicationsWaiting: 2, shortlisted: 1, invitations: 1, invitationFrom: "Zain Cafe", activeDeals: 2, deliverablesDueThisWeek: 2, owedToYou: 500000, markedPaidToConfirm: 125000 },
        attention: [
          { ...blank, id: "confirm_payment-p-1", kind: "confirm_payment", actorName: "Zain Cafe", campaignId: "c-1", campaignTitle: "Eid sweets box", dealId: "deal-1", paymentId: "p-1", amount: 125000, dueDate: "2027-01-08" },
          { ...blank, id: "invitation-a-7", kind: "invitation", actorName: "Zain Cafe", campaignId: "c-4", campaignTitle: "Invited one", applicationId: "a-7", dueDate: "2027-02-10", days: 25, budgetMin: 200000, budgetMax: 400000 },
        ],
        suggestedCampaigns: [{ campaign, brand: { id: "b-1", userId: "u-1", name: "Zain Cafe", logo: null, cityId: "", industryId: "", website: "", deleted: false }, myApplication: null, eligible: true, closesInDays: 12 }],
      }),
    );

    const dashboard = await apiSource.dashboards.creator();

    expect(await sent()).toEqual({ method: "GET", path: "/api/v1/me/dashboard/creator", auth: "Bearer token-1" });
    expect(dashboard.profile.profile).toMatchObject({ id: "p-1", displayName: "Ali Eats", nicheIds: ["food"] });
    expect(dashboard.profile.completeness.percent).toBe(40);
    expect(dashboard.staleAccounts).toEqual([
      { id: "acct-1", creatorId: "p-1", platform: "tiktok", handle: "@ali.eats", status: "connected", connectedAt: "2027-01-02T09:00:00Z", lastSyncedAt: "2027-02-18T03:30:00Z", latest: null, history: [], ageDays: 11, stale: true },
    ]);
    expect(dashboard.stats).toEqual({
      applicationsWaiting: 2,
      shortlisted: 1,
      invitations: 1,
      invitationFrom: "Zain Cafe",
      invitationFromBrand: { text: "Zain Cafe" },
      activeDeals: 2,
      deliverablesDueThisWeek: 2,
      owedToYou: 500000,
      markedPaidToConfirm: 125000,
    });
    expect(dashboard.attention[0]).toMatchObject({ kind: "confirm_payment", actor: { text: "Zain Cafe" }, paymentId: "p-1", amount: 125000, dealId: "deal-1" });
    expect(dashboard.attention[1]).toMatchObject({ kind: "invitation", applicationId: "a-7", budgetMin: 200000, budgetMax: 400000, days: 25 });
    expect(dashboard.suggestedCampaigns).toHaveLength(1);
    expect(dashboard.suggestedCampaigns[0]).toMatchObject({ campaign: { id: "c-1" }, brand: { name: "Zain Cafe" }, myApplication: null, closesInDays: 12 });
  });

  it("an empty dashboard has zeros and no invitation", async () => {
    fetchMock.mockImplementation(async () => json(200, { profile: { profile: { id: "p-1" } }, stats: { invitationFrom: null }, attention: [], suggestedCampaigns: [] }));
    const dashboard = await apiSource.dashboards.creator();
    expect(dashboard.stats).toMatchObject({ applicationsWaiting: 0, invitations: 0, invitationFrom: null, invitationFromBrand: null, owedToYou: 0 });
    expect(dashboard.attention).toEqual([]);
  });
});

describe("a deleted account's name (THE-38 N-11, NFR-06)", () => {
  it("a deal keeps the name the API sends; anywhere else the person is a deleted account in the reader's language", () => {
    const kept = toBrandRef({ id: "b-1", name: "Zain Cafe", deleted: true });
    expect(textOf(kept, "name", "ar")).toBe("Zain Cafe");

    const gone = toBrandRef({ id: "b-1", name: "", deleted: true });
    expect(textOf(gone, "name", "en")).toBe(deletedAccountName.en);
    expect(textOf(gone, "name", "ar")).toBe(deletedAccountName.ar);
    expect(textOf(gone, "name", "ckb")).toBe(deletedAccountName.ckb);

    const creator = toCreatorRef({ id: "p-1", displayName: "", deleted: true });
    expect(textOf(creator, "displayName", "ckb")).toBe(deletedAccountName.ckb);
    expect(textOf(toCreatorRef({ id: "p-1", displayName: "Ali Eats", deleted: false }), "displayName", "ar")).toBe("Ali Eats");
  });
});
