import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { setAccessTokenSource } from "@/lib/api/client";
import { apiSource } from "../apiSource";

const brand = { id: "b-1", userId: "u-1", name: "Zain Cafe", logo: null, cityId: "baghdad", industryId: "food_drink", website: "" };
const creator = { id: "cr-1", userId: "u-2", displayName: "Ali Eats", photo: null, cityId: "baghdad", nicheIds: ["food"], verified: false };
const dispute = { raisedBy: "creator", raisedByUserId: "u-2", reason: "The reel was posted without the product.", raisedAt: "2026-12-22T09:00:00Z", previousState: "active", settledAt: null, outcome: null, adminNote: null };
const deal = { id: "d-1", campaignId: "c-1", brandId: "b-1", creatorId: "cr-1", applicationId: "a-1", state: "disputed", currentVersion: 1, lockedVersion: 1, totalPrice: 250_000, revisionsUsed: 0, createdAt: "2026-12-20T09:00:00Z", startedAt: "2026-12-20T10:00:00Z", completedAt: null, cancelledAt: null, dispute };
const summary = { deal, campaign: { id: "c-1", title: "Eid sweets box" }, brand, creator, deliverablesApproved: 0, deliverablesTotal: 1, nextStep: "with_admin", unreadMessages: 0 };
const terms = {
  id: "t-1",
  dealId: "d-1",
  version: 1,
  deliverables: [{ title: "Unboxing reel", type: "reel", platform: "instagram", dueDate: "2027-01-10" }],
  price: 250_000,
  revisions: 1,
  usageRights: "organic_repost_3m",
  payments: [{ trigger: "on_start", amount: 250_000, dueDate: "2026-12-29" }],
  editedBy: "system",
  editedByUserId: null,
  createdAt: "2026-12-20T09:00:00Z",
  acceptedByBrandAt: "2026-12-20T10:00:00Z",
  acceptedByCreatorAt: "2026-12-20T10:00:00Z",
  lockedAt: "2026-12-20T10:00:00Z",
  changes: [],
};
const payment = { id: "p-1", dealId: "d-1", sequence: 1, amount: 250_000, currency: "IQD", dueDate: "2026-12-29", state: "marked_paid", trigger: "on_start", reference: null, receipt: null, markedPaidAt: "2026-12-21T09:00:00Z", confirmedAt: null, notReceivedNote: null, autoConfirmsOn: null, closedByAdminAt: null, can: { markPaid: false, unmark: false, confirm: false, reportNotReceived: false } };
const totals = { agreed: 250_000, owed: 0, owedCount: 0, markedPaid: 250_000, markedPaidCount: 1, confirmed: 0, confirmedCount: 0, overdue: 0, overdueCount: 0, overdueMaxDays: 0, outstanding: 250_000, outstandingCount: 1 };
const detail = {
  ...summary,
  viewerParty: null,
  terms,
  deliverables: [],
  payments: [payment],
  totals,
  revisionsLeft: 1,
  can: { editTerms: false, acceptTerms: false, cancel: false, sendMessage: false, raiseDispute: false, withdrawDispute: false, settleDispute: true },
};
const userRow = {
  user: { id: "u-9", email: "new@example.com", displayName: "Noor", role: "CREATOR", status: "active", reviewStatus: "pending", emailVerified: true, locale: "en", createdAt: "2026-12-26T08:00:00Z" },
  name: "Noor",
  image: null,
  document: null,
  hasConnectedAccount: null,
};

const fetchMock = vi.fn<(request: Request) => Promise<Response>>();
const json = (status: number, body: unknown) => new Response(JSON.stringify(body), { status, headers: { "Content-Type": status < 400 ? "application/json" : "application/problem+json" } });

async function sentAll() {
  return Promise.all(
    fetchMock.mock.calls.map(async ([request]) => {
      const url = new URL(request.url);
      const text = await request.clone().text();
      return { method: request.method, path: url.pathname + url.search, auth: request.headers.get("Authorization"), body: text ? JSON.parse(text) : null };
    }),
  );
}

function answer(routes: Record<string, () => Response>) {
  fetchMock.mockImplementation(async (request) => {
    const url = new URL(request.url);
    const route = routes[`${request.method} ${url.pathname}`];
    if (!route) throw new Error(`No answer for ${request.method} ${url.pathname}`);
    return route();
  });
}

beforeEach(() => {
  vi.stubGlobal("fetch", fetchMock);
  setAccessTokenSource(() => "token-1");
});

afterEach(() => {
  fetchMock.mockReset();
  vi.unstubAllGlobals();
  setAccessTokenSource(null);
});

describe("admin.overview (THE-23 AD-01, PRD AD1)", () => {
  it("reads every number, the disputes waiting and the accounts to review", async () => {
    answer({
      "GET /api/v1/admin/overview": () =>
        json(200, {
          users: { total: 12, brands: 4, creators: 8 },
          campaigns: { open: 3, drafts: 2 },
          signedContracts: 7,
          pilotGate: 20,
          disputes: { open: 1, oldestDays: 5 },
          dealsByState: { negotiating: 2, active: 3, inReview: 1, completed: 4, cancelled: 1, disputed: 1 },
          disputesWaiting: [summary],
          accountsToReview: [userRow],
        }),
    });
    const overview = await apiSource.admin.overview();
    expect(await sentAll()).toEqual([{ method: "GET", path: "/api/v1/admin/overview", auth: "Bearer token-1", body: null }]);
    expect(overview).toMatchObject({
      users: { total: 12, brands: 4, creators: 8 },
      campaigns: { open: 3, drafts: 2 },
      signedContracts: 7,
      pilotGate: 20,
      disputes: { open: 1, oldestDays: 5 },
      dealsByState: { negotiating: 2, active: 3, in_review: 1, completed: 4, cancelled: 1, disputed: 1 },
    });
    expect(overview.disputesWaiting).toHaveLength(1);
    expect(overview.disputesWaiting[0].deal.dispute).toEqual(dispute);
    expect(overview.disputesWaiting[0].creator.displayName).toBe("Ali Eats");
    expect(overview.accountsToReview[0]).toMatchObject({ name: "Noor", user: { id: "u-9", reviewStatus: "pending" } });
  });

  it("fills an empty answer with zeros, and reports 403 as not_allowed", async () => {
    answer({ "GET /api/v1/admin/overview": () => json(200, {}) });
    expect(await apiSource.admin.overview()).toEqual({
      users: { total: 0, brands: 0, creators: 0 },
      campaigns: { open: 0, drafts: 0 },
      signedContracts: 0,
      pilotGate: 0,
      disputes: { open: 0, oldestDays: 0 },
      dealsByState: { negotiating: 0, active: 0, in_review: 0, completed: 0, cancelled: 0, disputed: 0 },
      disputesWaiting: [],
      accountsToReview: [],
    });
    fetchMock.mockImplementationOnce(async () => json(403, { status: 403, code: "not_allowed" }));
    await expect(apiSource.admin.overview()).rejects.toMatchObject({ code: "not_allowed" });
  });
});

describe("admin.listDeals and getDeal (THE-23 AD-03, PRD AD2)", () => {
  it("sends the filters it was given and reads each row with its dispute and its age", async () => {
    answer({ "GET /api/v1/admin/deals": () => json(200, [{ ...summary, disputeRaisedDaysAgo: 5 }, { ...summary, deal: { ...deal, id: "d-2", state: "active", dispute: null }, disputeRaisedDaysAgo: null }]) });
    const rows = await apiSource.admin.listDeals({ disputesOnly: true, state: "disputed", text: "eid" });
    expect((await sentAll())[0]).toMatchObject({ method: "GET", path: "/api/v1/admin/deals?state=disputed&disputesOnly=true&text=eid", auth: "Bearer token-1" });
    expect(rows.map((row) => [row.deal.id, row.deal.state, row.disputeRaisedDaysAgo])).toEqual([
      ["d-1", "disputed", 5],
      ["d-2", "active", null],
    ]);
    expect(rows[0].deal.dispute).toEqual(dispute);
    expect(rows[0].nextStep).toBe("with_admin");
  });

  it("sends no filter for every deal", async () => {
    answer({ "GET /api/v1/admin/deals": () => json(200, []) });
    expect(await apiSource.admin.listDeals()).toEqual([]);
    expect((await sentAll())[0].path).toBe("/api/v1/admin/deals");
    await apiSource.admin.listDeals({ disputesOnly: false, text: "" });
    expect((await sentAll())[1].path).toBe("/api/v1/admin/deals");
  });

  it("reads one deal as its two sides see it, with every version and only the settlement open to the admin", async () => {
    answer({ "GET /api/v1/admin/deals/d-1": () => json(200, detail), "GET /api/v1/deals/d-1/terms": () => json(200, [terms]) });
    const result = await apiSource.admin.getDeal("d-1");
    expect((await sentAll()).map((request) => request.path).sort()).toEqual(["/api/v1/admin/deals/d-1", "/api/v1/deals/d-1/terms"]);
    expect(result.viewerParty).toBeNull();
    expect(result.can).toEqual({ editTerms: false, acceptTerms: false, cancel: false, raiseDispute: false, withdrawDispute: false, settleDispute: true, sendMessage: false });
    expect(result.versions).toHaveLength(1);
    expect(result.payments[0]).toMatchObject({ state: "marked_paid", closedByAdminAt: null });
    fetchMock.mockImplementation(async () => json(404, { status: 404, code: "deal_not_found" }));
    await expect(apiSource.admin.getDeal("d-9")).rejects.toMatchObject({ code: "deal_not_found" });
  });
});

describe("admin.settleDispute (THE-23 AD-04, FR-24)", () => {
  it("posts the outcome and the note and reads the settled deal, with the payments closed as they stood", async () => {
    const settled = {
      ...detail,
      deal: { ...deal, state: "completed", completedAt: "2026-12-27T12:00:00Z", dispute: { ...dispute, settledAt: "2026-12-27T12:00:00Z", outcome: "complete", adminNote: "Closed as it stands." } },
      payments: [{ ...payment, closedByAdminAt: "2026-12-27T12:00:00Z" }],
      totals: { ...totals, markedPaid: 0, markedPaidCount: 0, outstanding: 0, outstandingCount: 0 },
      can: { ...detail.can, settleDispute: false },
    };
    answer({ "POST /api/v1/admin/deals/d-1/settle": () => json(200, settled), "GET /api/v1/deals/d-1/terms": () => json(200, [terms]) });
    const result = await apiSource.admin.settleDispute("d-1", { outcome: "complete", note: "Closed as it stands." });
    expect((await sentAll())[0]).toEqual({ method: "POST", path: "/api/v1/admin/deals/d-1/settle", auth: "Bearer token-1", body: { outcome: "complete", note: "Closed as it stands." } });
    expect(result.deal).toMatchObject({ state: "completed", dispute: { outcome: "complete", adminNote: "Closed as it stands.", settledAt: "2026-12-27T12:00:00Z" } });
    expect(result.payments[0]).toMatchObject({ state: "marked_paid", closedByAdminAt: "2026-12-27T12:00:00Z" });
    expect(result.totals.outstanding).toBe(0);
    expect(result.can.settleDispute).toBe(false);
  });

  it("reports a missing note and a deal that is not disputed", async () => {
    fetchMock.mockImplementationOnce(async () => json(400, { status: 400, code: "note_required" }));
    await expect(apiSource.admin.settleDispute("d-1", { outcome: "cancel", note: "" })).rejects.toMatchObject({ code: "note_required" });
    fetchMock.mockImplementationOnce(async () => json(409, { status: 409, code: "invalid_state" }));
    await expect(apiSource.admin.settleDispute("d-1", { outcome: "cancel", note: "Again" })).rejects.toMatchObject({ code: "invalid_state" });
  });
});

describe("admin.closeCampaign (THE-23 AD-06, FR-09)", () => {
  it("posts the note and reads the closed campaign with it", async () => {
    answer({ "POST /api/v1/admin/campaigns/c-1/close": () => json(200, { id: "c-1", brandId: "b-1", title: "Eid sweets box", state: "closed", closedAt: "2026-12-27T12:00:00Z", closingNote: "The brief asks for ID numbers." }) });
    const campaign = await apiSource.admin.closeCampaign("c-1", "The brief asks for ID numbers.");
    expect(await sentAll()).toEqual([{ method: "POST", path: "/api/v1/admin/campaigns/c-1/close", auth: "Bearer token-1", body: { note: "The brief asks for ID numbers." } }]);
    expect(campaign).toMatchObject({ id: "c-1", state: "closed", closedAt: "2026-12-27T12:00:00Z", closingNote: "The brief asks for ID numbers." });
  });

  it("reports a campaign that is not open and a missing note", async () => {
    fetchMock.mockImplementationOnce(async () => json(409, { status: 409, code: "invalid_state" }));
    await expect(apiSource.admin.closeCampaign("c-1", "Again")).rejects.toMatchObject({ code: "invalid_state" });
    fetchMock.mockImplementationOnce(async () => json(400, { status: 400, code: "note_required" }));
    await expect(apiSource.admin.closeCampaign("c-1", " ")).rejects.toMatchObject({ code: "note_required" });
  });
});

describe("admin.history (THE-23 AD-07, PRD AD2)", () => {
  it("asks for one subject and reads who, from, to and when, with no name for the system", async () => {
    answer({
      "GET /api/v1/admin/audit": () =>
        json(200, [
          { id: "h-1", entityType: "deal", entityId: "d-1", action: "dispute_raised", from: "ACTIVE", to: "DISPUTED", actorId: "u-2", actorName: "Ali Eats", actorRole: "creator", at: "2026-12-22T09:00:00Z" },
          { id: "h-2", entityType: "payment", entityId: "p-1", action: "auto_confirmed", from: "MARKED_PAID", to: "CONFIRMED", actorId: null, actorName: "system", actorRole: null, at: "2026-12-23T00:20:00Z" },
        ]),
    });
    const rows = await apiSource.admin.history("deal", "d-1");
    expect(await sentAll()).toEqual([{ method: "GET", path: "/api/v1/admin/audit?entityType=deal&entityId=d-1", auth: "Bearer token-1", body: null }]);
    expect(rows).toEqual([
      { id: "h-1", entityType: "deal", entityId: "d-1", action: "dispute_raised", from: "ACTIVE", to: "DISPUTED", actorId: "u-2", actorName: "Ali Eats", actorRole: "creator", at: "2026-12-22T09:00:00Z" },
      { id: "h-2", entityType: "payment", entityId: "p-1", action: "auto_confirmed", from: "MARKED_PAID", to: "CONFIRMED", actorId: null, actorName: null, actorRole: null, at: "2026-12-23T00:20:00Z" },
    ]);
    fetchMock.mockImplementationOnce(async () => json(403, { status: 403, code: "not_allowed" }));
    await expect(apiSource.admin.history("user", "u-1")).rejects.toMatchObject({ code: "not_allowed" });
  });
});
