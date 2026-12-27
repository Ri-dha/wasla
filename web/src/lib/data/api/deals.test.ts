import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { setAccessTokenSource } from "@/lib/api/client";
import { apiSource } from "../apiSource";
import type { TermsInput } from "../types";

const brand = { id: "b-1", userId: "u-1", name: "Zain Cafe", logo: null, cityId: "baghdad", industryId: "food_drink", website: "" };
const creator = { id: "cr-1", userId: "u-2", displayName: "Ali Eats", photo: null, cityId: "baghdad", nicheIds: ["food"], verified: false };
const deal = { id: "d-1", campaignId: "c-1", brandId: "b-1", creatorId: "cr-1", applicationId: "a-1", state: "negotiating", currentVersion: 2, lockedVersion: null, totalPrice: 300_000, revisionsUsed: 0, createdAt: "2026-12-20T09:00:00Z", startedAt: null, completedAt: null, cancelledAt: null };
const input: TermsInput = {
  deliverables: [{ title: "Unboxing reel", type: "reel", platform: "instagram", dueDate: "2027-01-10" }],
  price: 300_000,
  revisions: 2,
  usageRights: "paid_ads_3m",
  payments: [
    { trigger: "on_start", amount: 150_000, dueDate: "2026-12-29" },
    { trigger: "after_approval", amount: 150_000, dueDate: "2027-01-17" },
  ],
};
const first = { id: "t-1", dealId: "d-1", version: 1, ...input, price: 250_000, revisions: 1, usageRights: "organic_repost_3m", editedBy: "system", editedByUserId: null, createdAt: "2026-12-20T09:00:00Z", acceptedByBrandAt: null, acceptedByCreatorAt: "2026-12-20T10:00:00Z", lockedAt: null, changes: [] };
const second = {
  id: "t-2",
  dealId: "d-1",
  version: 2,
  ...input,
  editedBy: "brand",
  editedByUserId: "u-1",
  createdAt: "2026-12-21T09:00:00Z",
  acceptedByBrandAt: "2026-12-21T09:00:00Z",
  acceptedByCreatorAt: null,
  lockedAt: null,
  changes: [
    { field: "price", from: "250000", to: "300000", subject: null },
    { field: "revisions", from: "1", to: "2", subject: null },
    { field: "usageRights", from: "organic_repost_3m", to: "paid_ads_3m", subject: null },
    { field: "deliverableDueDate", from: "2027-01-08", to: "2027-01-10", subject: "Unboxing reel" },
  ],
};
const totals = { agreed: 300_000, owed: 0, owedCount: 0, markedPaid: 0, markedPaidCount: 0, confirmed: 0, confirmedCount: 0, overdue: 0, overdueCount: 0, overdueMaxDays: 0, outstanding: 0, outstandingCount: 0 };
const detail = {
  deal,
  campaign: { id: "c-1", title: "Eid sweets box" },
  brand,
  creator,
  deliverablesApproved: 0,
  deliverablesTotal: 0,
  nextStep: "review_terms",
  viewerParty: "creator",
  terms: second,
  deliverables: [],
  payments: [],
  totals,
  revisionsLeft: 2,
  can: { editTerms: true, acceptTerms: true, cancel: true, sendMessage: true },
};
const changes = [
  { field: "price", from: 250_000, to: 300_000 },
  { field: "revisions", from: 1, to: 2 },
  { field: "usageRights", from: "organic_repost_3m", to: "paid_ads_3m" },
  { field: "deliverableDueDate", from: "2027-01-08", to: "2027-01-10", subject: "Unboxing reel" },
];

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

/** Answers each request by its method and path. */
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

describe("deals.list (THE-18 D-09, PRD D1)", () => {
  it("asks for the tab and reads the rows with both parties, the next step and the counts per tab", async () => {
    const row = { deal, campaign: { id: "c-1", title: "Eid sweets box" }, brand, creator, deliverablesApproved: 0, deliverablesTotal: 0, nextStep: "review_terms", unreadMessages: 3 };
    answer({ "GET /api/v1/me/deals": () => json(200, { rows: [row], counts: { all: 6, negotiating: 1, active: 1, inReview: 1, completed: 1, cancelledOrDisputed: 2 } }) });
    const list = await apiSource.deals.list("negotiating");
    expect(await sentAll()).toEqual([{ method: "GET", path: "/api/v1/me/deals?tab=negotiating", auth: "Bearer token-1", body: null }]);
    expect(list.counts).toEqual({ all: 6, negotiating: 1, active: 1, in_review: 1, completed: 1, cancelled_or_disputed: 2 });
    expect(list.rows).toEqual([{ ...row, deal: { ...deal, dispute: null }, brand, creator }]);
  });

  it("sends no tab for every deal, and reports a signed-out answer", async () => {
    answer({ "GET /api/v1/me/deals": () => json(200, { rows: [], counts: {} }) });
    const list = await apiSource.deals.list();
    expect((await sentAll())[0].path).toBe("/api/v1/me/deals");
    expect(list).toEqual({ rows: [], counts: { all: 0, negotiating: 0, active: 0, in_review: 0, completed: 0, cancelled_or_disputed: 0 } });
    fetchMock.mockImplementation(async () => new Response(null, { status: 401 }));
    await expect(apiSource.deals.list()).rejects.toMatchObject({ code: "not_signed_in" });
  });
});

describe("deals.get (THE-18 D-10, D-11, FR-03, FR-18)", () => {
  it("reads the deal and every version, with the changes as numbers where they are numbers", async () => {
    answer({ "GET /api/v1/deals/d-1": () => json(200, detail), "GET /api/v1/deals/d-1/terms": () => json(200, [second, first]) });
    const result = await apiSource.deals.get("d-1");
    expect((await sentAll()).map((call) => `${call.method} ${call.path} ${call.auth}`).sort()).toEqual(["GET /api/v1/deals/d-1 Bearer token-1", "GET /api/v1/deals/d-1/terms Bearer token-1"]);
    expect(result.deal).toEqual({ ...deal, dispute: null });
    expect(result.viewerParty).toBe("creator");
    expect(result.nextStep).toBe("review_terms");
    expect(result.terms).toEqual({ ...second, changes });
    expect(result.versions.map((version) => version.version)).toEqual([2, 1]);
    expect(result.versions[1].changes).toEqual([]);
    expect(result.totals).toEqual(totals);
    expect(result.revisionsLeft).toBe(2);
    expect(result.history).toEqual([]);
  });

  it("takes what the viewer may do from the API, sending a message and the dispute moves included (THE-23)", async () => {
    answer({ "GET /api/v1/deals/d-1": () => json(200, detail), "GET /api/v1/deals/d-1/terms": () => json(200, [second, first]) });
    expect((await apiSource.deals.get("d-1")).can).toEqual({ editTerms: true, acceptTerms: true, cancel: true, raiseDispute: false, withdrawDispute: false, settleDispute: false, sendMessage: true });
    answer({ "GET /api/v1/deals/d-1": () => json(200, { ...detail, can: { ...detail.can, raiseDispute: true } }), "GET /api/v1/deals/d-1/terms": () => json(200, [second, first]) });
    expect((await apiSource.deals.get("d-1")).can.raiseDispute).toBe(true);
  });

  it("reads an admin's view with no party, and the deliverables and payments of a started deal", async () => {
    const locked = { ...second, acceptedByCreatorAt: "2026-12-22T09:00:00Z", lockedAt: "2026-12-22T09:00:00Z" };
    const deliverable = { id: "dl-1", dealId: "d-1", title: "Unboxing reel", type: "reel", platform: "instagram", dueDate: "2027-01-10", state: "todo", postUrl: null, screenshot: null, submittedAt: null, approvedAt: null, changeNote: null, daysLate: 4, can: { submit: false, approve: false, requestChanges: false } };
    const payment = { id: "p-1", dealId: "d-1", sequence: 1, amount: 150_000, currency: "IQD", dueDate: "2026-12-29", state: "overdue", trigger: "on_start", reference: null, receipt: null, markedPaidAt: null, confirmedAt: null, notReceivedNote: null, autoConfirmsOn: null, can: { markPaid: false, unmark: false, confirm: false, reportNotReceived: false } };
    const started = {
      ...detail,
      deal: { ...deal, state: "active", lockedVersion: 2, startedAt: "2026-12-22T09:00:00Z" },
      viewerParty: null,
      terms: locked,
      deliverables: [deliverable],
      payments: [payment],
      deliverablesTotal: 1,
      nextStep: "payment_overdue",
      totals: { ...totals, owed: 300_000, owedCount: 2, overdue: 150_000, overdueCount: 1, overdueMaxDays: 3, outstanding: 300_000, outstandingCount: 2 },
      can: { editTerms: false, acceptTerms: false, cancel: false },
    };
    answer({ "GET /api/v1/deals/d-1": () => json(200, started), "GET /api/v1/deals/d-1/terms": () => json(200, [locked, first]) });
    const result = await apiSource.deals.get("d-1");
    expect(result.viewerParty).toBeNull();
    expect(result.deal).toMatchObject({ state: "active", lockedVersion: 2, startedAt: "2026-12-22T09:00:00Z" });
    expect(result.terms.lockedAt).toBe("2026-12-22T09:00:00Z");
    expect(result.deliverables).toEqual([{ ...deliverable, metrics: null }]);
    expect(result.payments).toEqual([{ ...payment, closedByAdminAt: null }]);
    expect(result.totals).toMatchObject({ overdue: 150_000, overdueMaxDays: 3 });
    expect(result.can).toMatchObject({ editTerms: false, acceptTerms: false, cancel: false });
  });

  it("reports a deal that is not the viewer's as not found (FR-03)", async () => {
    fetchMock.mockImplementation(async () => json(404, { status: 404, code: "deal_not_found" }));
    await expect(apiSource.deals.get("d-9")).rejects.toMatchObject({ code: "deal_not_found" });
  });
});

describe("deals.listTermsVersions (THE-18 D-12, FR-18)", () => {
  it("reads every version, newest first, each with its changes", async () => {
    answer({ "GET /api/v1/deals/d-1/terms": () => json(200, [second, first]) });
    const versions = await apiSource.deals.listTermsVersions("d-1");
    expect(await sentAll()).toEqual([{ method: "GET", path: "/api/v1/deals/d-1/terms", auth: "Bearer token-1", body: null }]);
    expect(versions).toEqual([
      { ...second, changes },
      { ...first, changes: [] },
    ]);
  });
});

describe("deals.editTerms (THE-18 D-11, FR-18)", () => {
  it("posts the whole draft and returns the new version, accepted by its editor only", async () => {
    answer({ "POST /api/v1/deals/d-1/terms": () => json(201, second) });
    const terms = await apiSource.deals.editTerms("d-1", input);
    expect(await sentAll()).toEqual([{ method: "POST", path: "/api/v1/deals/d-1/terms", auth: "Bearer token-1", body: input }]);
    expect(terms).toMatchObject({ version: 2, editedBy: "brand", acceptedByBrandAt: "2026-12-21T09:00:00Z", acceptedByCreatorAt: null, lockedAt: null });
    expect(terms.changes).toEqual(changes);
  });

  it.each([
    [409, "invalid_state", "invalid_state"],
    [400, "payments_mismatch", "payments_mismatch"],
    [404, "deal_not_found", "deal_not_found"],
    [403, "not_allowed", "not_allowed"],
  ] as const)("reports %i %s as %s", async (status, code, expected) => {
    fetchMock.mockImplementation(async () => json(status, { status, code }));
    await expect(apiSource.deals.editTerms("d-1", input)).rejects.toMatchObject({ code: expected });
  });

  it("names the refused field of a validation problem", async () => {
    fetchMock.mockImplementation(async () => json(400, { status: 400, code: "validation_failed", fields: { "deliverables.dueDate": "Choose a date that has not passed" } }));
    await expect(apiSource.deals.editTerms("d-1", input)).rejects.toMatchObject({ code: "validation", details: { field: "deliverables.dueDate" } });
  });
});

describe("deals.acceptTerms (THE-18 D-11, FR-19)", () => {
  it("posts the version, then reads the versions again for the page", async () => {
    const accepted = { ...second, acceptedByCreatorAt: "2026-12-22T09:00:00Z", lockedAt: "2026-12-22T09:00:00Z" };
    const active = { ...detail, deal: { ...deal, state: "active", lockedVersion: 2, startedAt: "2026-12-22T09:00:00Z" }, terms: accepted, can: { editTerms: false, acceptTerms: false, cancel: false } };
    answer({ "POST /api/v1/deals/d-1/terms/2/accept": () => json(200, active), "GET /api/v1/deals/d-1/terms": () => json(200, [accepted, first]) });
    const result = await apiSource.deals.acceptTerms("d-1", 2);
    expect(await sentAll()).toEqual([
      { method: "POST", path: "/api/v1/deals/d-1/terms/2/accept", auth: "Bearer token-1", body: null },
      { method: "GET", path: "/api/v1/deals/d-1/terms", auth: "Bearer token-1", body: null },
    ]);
    expect(result.deal.state).toBe("active");
    expect(result.deal.lockedVersion).toBe(2);
    expect(result.terms.lockedAt).toBe("2026-12-22T09:00:00Z");
    expect(result.versions[0].lockedAt).toBe("2026-12-22T09:00:00Z");
  });

  it("reports a version that is no longer the newest as stale, and a deal that is not negotiating", async () => {
    fetchMock.mockImplementationOnce(async () => json(409, { status: 409, code: "stale_version" }));
    await expect(apiSource.deals.acceptTerms("d-1", 1)).rejects.toMatchObject({ code: "stale_version" });
    fetchMock.mockImplementationOnce(async () => json(409, { status: 409, code: "invalid_state" }));
    await expect(apiSource.deals.acceptTerms("d-1", 2)).rejects.toMatchObject({ code: "invalid_state" });
  });
});

describe("deals.cancel (THE-18 D-11, PRD D7)", () => {
  it("posts the cancel and returns the cancelled deal with its versions", async () => {
    const cancelled = { ...detail, deal: { ...deal, state: "cancelled", cancelledAt: "2026-12-22T09:00:00Z" }, nextStep: "cancelled", can: { editTerms: false, acceptTerms: false, cancel: false } };
    answer({ "POST /api/v1/deals/d-1/cancel": () => json(200, cancelled), "GET /api/v1/deals/d-1/terms": () => json(200, [second, first]) });
    const result = await apiSource.deals.cancel("d-1");
    expect((await sentAll())[0]).toEqual({ method: "POST", path: "/api/v1/deals/d-1/cancel", auth: "Bearer token-1", body: null });
    expect(result.deal).toMatchObject({ state: "cancelled", cancelledAt: "2026-12-22T09:00:00Z" });
    expect(result.nextStep).toBe("cancelled");
    expect(result.versions).toHaveLength(2);
  });

  it("reports an active deal as one that cannot be cancelled", async () => {
    fetchMock.mockImplementation(async () => json(409, { status: 409, code: "invalid_state" }));
    await expect(apiSource.deals.cancel("d-1")).rejects.toMatchObject({ code: "invalid_state" });
  });
});

describe("deals.raiseDispute and withdrawDispute (THE-23 D-07, FR-24)", () => {
  const dispute = { raisedBy: "creator", raisedByUserId: "u-2", reason: "The reel was posted without the product.", raisedAt: "2026-12-27T09:00:00Z", previousState: "active", settledAt: null, outcome: null, adminNote: null };
  const disputed = {
    ...detail,
    deal: { ...deal, state: "disputed", dispute },
    nextStep: "with_admin",
    can: { editTerms: false, acceptTerms: false, cancel: false, sendMessage: true, raiseDispute: false, withdrawDispute: true, settleDispute: false },
  };

  it("posts the reason and reads the disputed deal with its dispute and what the viewer may do", async () => {
    answer({ "POST /api/v1/deals/d-1/dispute": () => json(200, disputed), "GET /api/v1/deals/d-1/terms": () => json(200, [second, first]) });
    const result = await apiSource.deals.raiseDispute("d-1", dispute.reason);
    expect((await sentAll())[0]).toEqual({ method: "POST", path: "/api/v1/deals/d-1/dispute", auth: "Bearer token-1", body: { reason: dispute.reason } });
    expect(result.deal.state).toBe("disputed");
    expect(result.deal.dispute).toEqual(dispute);
    expect(result.can).toEqual({ editTerms: false, acceptTerms: false, cancel: false, raiseDispute: false, withdrawDispute: true, settleDispute: false, sendMessage: true });
    expect(result.versions).toHaveLength(2);
  });

  it("reports a deal that cannot be disputed and a reason that is too short", async () => {
    fetchMock.mockImplementationOnce(async () => json(409, { status: 409, code: "invalid_state" }));
    await expect(apiSource.deals.raiseDispute("d-1", dispute.reason)).rejects.toMatchObject({ code: "invalid_state" });
    fetchMock.mockImplementationOnce(async () => json(400, { status: 400, code: "validation_failed", fields: { reason: "Say what the problem is" } }));
    await expect(apiSource.deals.raiseDispute("d-1", "Late")).rejects.toMatchObject({ code: "validation" });
  });

  it("takes the dispute back and reads the deal where it was, with the dispute's outcome", async () => {
    const back = { ...detail, deal: { ...deal, state: "active", dispute: { ...dispute, settledAt: "2026-12-28T09:00:00Z", outcome: "withdrawn" } }, can: { ...disputed.can, raiseDispute: true, withdrawDispute: false } };
    answer({ "POST /api/v1/deals/d-1/dispute/withdraw": () => json(200, back), "GET /api/v1/deals/d-1/terms": () => json(200, [second, first]) });
    const result = await apiSource.deals.withdrawDispute("d-1");
    expect((await sentAll())[0]).toEqual({ method: "POST", path: "/api/v1/deals/d-1/dispute/withdraw", auth: "Bearer token-1", body: null });
    expect(result.deal).toMatchObject({ state: "active", dispute: { outcome: "withdrawn", settledAt: "2026-12-28T09:00:00Z" } });
    expect(result.can).toMatchObject({ raiseDispute: true, withdrawDispute: false });
    fetchMock.mockImplementationOnce(async () => json(403, { status: 403, code: "not_allowed" }));
    await expect(apiSource.deals.withdrawDispute("d-1")).rejects.toMatchObject({ code: "not_allowed" });
  });
});
