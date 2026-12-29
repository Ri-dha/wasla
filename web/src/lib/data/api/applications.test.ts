import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { setAccessTokenSource } from "@/lib/api/client";
import { apiSource } from "../apiSource";

const application = { id: "a-1", campaignId: "c-1", creatorId: "cr-1", state: "applied", origin: "application", pitch: "I film food.", proposedPrice: 250_000, createdAt: "2026-12-18T09:00:00Z", decidedAt: null, seenByBrand: false, dealId: null };
const brand = { id: "b-1", userId: "u-1", name: "Zain Cafe", logo: { id: "f-1", name: "logo.png", contentType: "image/png", size: 10, url: "/api/v1/public/files/f-1" }, cityId: "baghdad", industryId: "food_drink", website: "" };
const campaign = { id: "c-1", title: "Eid sweets box", platforms: ["instagram"], deliverableTypes: ["reel"], budgetMin: 200_000, budgetMax: 400_000, applicationDeadline: "2027-03-20", state: "open" };

const fetchMock = vi.fn<(request: Request) => Promise<Response>>();
const json = (status: number, body: unknown) => new Response(JSON.stringify(body), { status, headers: { "Content-Type": status < 400 ? "application/json" : "application/problem+json" } });

async function sent() {
  expect(fetchMock).toHaveBeenCalledTimes(1);
  const request = fetchMock.mock.calls[0][0];
  const url = new URL(request.url);
  const text = await request.clone().text();
  return { method: request.method, path: url.pathname + url.search, auth: request.headers.get("Authorization"), body: text ? JSON.parse(text) : null };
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

describe("applications.apply (THE-15 AP-07, PRD C4, FR-11)", () => {
  it("sends the pitch and the price and returns the application", async () => {
    fetchMock.mockImplementation(async () => json(201, application));
    const result = await apiSource.applications.apply("c-1", { pitch: "I film food.", proposedPrice: 250_000 });
    expect(await sent()).toEqual({ method: "POST", path: "/api/v1/campaigns/c-1/applications", auth: "Bearer token-1", body: { pitch: "I film food.", proposedPrice: 250_000 } });
    expect(result).toEqual(application);
  });

  it.each([
    [403, "email_unverified"],
    [403, "review_pending"],
    [403, "review_rejected"],
    [409, "invalid_state"],
    [409, "deadline_passed"],
    [409, "already_applied"],
    [404, "campaign_not_found"],
    [429, "rate_limited"],
  ] as const)("reports %i %s by its code (FR-02, FR-12, NFR-05)", async (status, code) => {
    fetchMock.mockImplementation(async () => json(status, { status, code }));
    await expect(apiSource.applications.apply("c-1", { pitch: "Mine", proposedPrice: 1 })).rejects.toMatchObject({ code });
  });

  it("names the refused field of a validation problem", async () => {
    fetchMock.mockImplementation(async () => json(400, { status: 400, code: "validation_failed", fields: { proposedPrice: "Enter a price" } }));
    await expect(apiSource.applications.apply("c-1", { pitch: "Mine", proposedPrice: 0 })).rejects.toMatchObject({ code: "validation", details: { field: "proposedPrice" } });
  });
});

describe("applications.withdraw (THE-15 AP-08, FR-11)", () => {
  it("withdraws by id and returns the application", async () => {
    fetchMock.mockImplementation(async () => json(200, { ...application, state: "withdrawn", decidedAt: "2026-12-19T09:00:00Z" }));
    const result = await apiSource.applications.withdraw("a-1");
    expect(await sent()).toEqual({ method: "POST", path: "/api/v1/me/applications/a-1/withdraw", auth: "Bearer token-1", body: null });
    expect(result).toMatchObject({ id: "a-1", state: "withdrawn", decidedAt: "2026-12-19T09:00:00Z" });
  });

  it("reports someone else's application and one already decided by their codes (FR-03)", async () => {
    fetchMock.mockImplementationOnce(async () => json(404, { status: 404, code: "application_not_found" }));
    await expect(apiSource.applications.withdraw("a-9")).rejects.toMatchObject({ code: "application_not_found" });
    fetchMock.mockImplementationOnce(async () => json(409, { status: 409, code: "invalid_state" }));
    await expect(apiSource.applications.withdraw("a-1")).rejects.toMatchObject({ code: "invalid_state" });
  });
});

describe("applications.listMine (THE-15 AP-08, PRD C4)", () => {
  it("reads the rows with their campaign and brand, the counts, and no invitations", async () => {
    fetchMock.mockImplementation(async () =>
      json(200, { invitations: [], rows: [{ application, campaign, brand, dealState: null }], counts: { all: 1, waiting: 1, shortlisted: 0, accepted: 0, rejected: 0, withdrawn: 0 } }),
    );
    const mine = await apiSource.applications.listMine();
    expect(await sent()).toEqual({ method: "GET", path: "/api/v1/me/applications", auth: "Bearer token-1", body: null });
    expect(mine).toEqual({ invitations: [], rows: [{ application, campaign, brand, dealState: null }], counts: { all: 1, waiting: 1, shortlisted: 0, accepted: 0, rejected: 0, withdrawn: 0 } });
  });

  it("reads the deal an accepted application led to and its state (THE-18 D-03, FR-17)", async () => {
    const accepted = { ...application, state: "accepted", dealId: "d-1" };
    fetchMock.mockImplementation(async () =>
      json(200, { invitations: [], rows: [{ application: accepted, campaign, brand, dealState: "negotiating" }], counts: { all: 1, waiting: 0, shortlisted: 0, accepted: 1, rejected: 0, withdrawn: 0 } }),
    );
    const mine = await apiSource.applications.listMine();
    expect(mine.rows[0]).toMatchObject({ application: { dealId: "d-1" }, dealState: "negotiating" });
  });
});

const creatorCard = {
  id: "cr-1",
  displayName: "Ali Eats",
  publicHandle: "ali-eats",
  photo: { id: "f-2", name: "ali.png", contentType: "image/png", size: 10, url: "/api/v1/public/files/f-2" },
  nicheIds: ["food"],
  cityId: "baghdad",
  country: "IQ",
  languageIds: ["ar", "en"],
  verified: false,
  accounts: [],
  primary: null,
  startingRate: { platform: "tiktok", format: "video", price: 150_000 },
  joinedAt: "2026-11-01T09:00:00Z",
};
const counts = { applicants: 2, newApplicants: 1, newVerifiedApplicants: 0, shortlisted: 1, invited: 0, rejected: 1, deals: 0, dealsInProgress: 0 };

describe("applications.listForCampaign (THE-16 AP-11, PRD C5, FR-13)", () => {
  it("asks for the tab, the search, the sort and the page, and reads rows with their creator card and the counts", async () => {
    fetchMock.mockImplementation(async () => json(200, { items: [{ application, creator: creatorCard }], total: 6, page: 2, pageSize: 5, pageCount: 2, counts }));
    const list = await apiSource.applications.listForCampaign("c-1", { tab: "shortlist", text: " ali ", sort: "price", page: 2, pageSize: 5 });
    expect(await sent()).toEqual({ method: "GET", path: "/api/v1/me/campaigns/c-1/applications?tab=shortlist&text=ali&sort=price&page=2&pageSize=5", auth: "Bearer token-1", body: null });
    expect(list).toEqual({
      items: [{ application, creator: { ...creatorCard, saved: false, invitedCampaignIds: [] } }],
      total: 6,
      page: 2,
      pageSize: 5,
      pageCount: 2,
      counts,
    });
  });

  it.each(["engagement", "followers", "newest"] as const)("sends the %s sort and the platform filter (THE-24 ST-09, FR-16)", async (sort) => {
    fetchMock.mockImplementation(async () => json(200, { items: [], total: 0, page: 1, pageSize: 5, pageCount: 1, counts }));
    const list = await apiSource.applications.listForCampaign("c-1", { sort, platform: "instagram" });
    expect((await sent()).path).toBe(`/api/v1/me/campaigns/c-1/applications?platform=instagram&sort=${sort}`);
    expect(list).toMatchObject({ items: [], total: 0, pageCount: 1 });
  });

  it("asks for newest first and no platform when none is chosen", async () => {
    fetchMock.mockImplementation(async () => json(200, { items: [], total: 0, page: 1, pageSize: 5, pageCount: 1, counts }));
    await apiSource.applications.listForCampaign("c-1");
    expect((await sent()).path).toBe("/api/v1/me/campaigns/c-1/applications?sort=newest");
  });

  it("marks a row whose creator has no card as unavailable", async () => {
    fetchMock.mockImplementation(async () => json(200, { items: [{ application, creator: null }], total: 1, page: 1, pageSize: 5, pageCount: 1, counts }));
    const { items } = await apiSource.applications.listForCampaign("c-1");
    expect(items[0]).toMatchObject({ application, unavailable: true, creator: { id: "cr-1", displayName: "", publicHandle: null, photo: null, startingRate: null } });
  });

  it("reports another brand's campaign by its code (FR-03)", async () => {
    fetchMock.mockImplementation(async () => json(404, { status: 404, code: "campaign_not_found" }));
    await expect(apiSource.applications.listForCampaign("c-9")).rejects.toMatchObject({ code: "campaign_not_found" });
  });
});

describe.each([
  ["shortlist", "shortlist", "shortlisted"],
  ["removeFromShortlist", "unshortlist", "applied"],
  ["reject", "reject", "rejected"],
] as const)("applications.%s (THE-16 AP-11, FR-13)", (method, move, state) => {
  it("posts the move and returns the application", async () => {
    fetchMock.mockImplementation(async () => json(200, { ...application, state, seenByBrand: true }));
    const result = await apiSource.applications[method]("a-1");
    expect(await sent()).toEqual({ method: "POST", path: `/api/v1/me/applications/a-1/${move}`, auth: "Bearer token-1", body: null });
    expect(result).toEqual({ ...application, state, seenByBrand: true });
  });

  it("reports a move the state does not allow and another brand's application by their codes (FR-03)", async () => {
    fetchMock.mockImplementationOnce(async () => json(409, { status: 409, code: "invalid_state" }));
    await expect(apiSource.applications[method]("a-1")).rejects.toMatchObject({ code: "invalid_state" });
    fetchMock.mockImplementationOnce(async () => json(404, { status: 404, code: "application_not_found" }));
    await expect(apiSource.applications[method]("a-9")).rejects.toMatchObject({ code: "application_not_found" });
  });
});

describe("applications.accept (THE-16 AP-11, FR-13)", () => {
  it("posts the move and returns the accepted application with the deal it opened (THE-18 D-03, FR-17)", async () => {
    const accepted = { ...application, state: "accepted", decidedAt: "2026-12-20T09:00:00Z", seenByBrand: true, dealId: "d-1" };
    fetchMock.mockImplementation(async () => json(200, accepted));
    const result = await apiSource.applications.accept("a-1");
    expect(await sent()).toEqual({ method: "POST", path: "/api/v1/me/applications/a-1/accept", auth: "Bearer token-1", body: null });
    expect(result).toEqual({ application: accepted, dealId: "d-1" });
  });

  it.each([
    [409, "invalid_state"],
    [409, "creator_unavailable"],
    [404, "application_not_found"],
  ] as const)("reports %i %s by its code", async (status, code) => {
    fetchMock.mockImplementation(async () => json(status, { status, code }));
    await expect(apiSource.applications.accept("a-1")).rejects.toMatchObject({ code });
  });
});

const invitation = { ...application, id: "a-2", state: "invited", origin: "invitation", pitch: "", proposedPrice: null, seenByBrand: true };

describe("applications.invite (THE-17 AP-12, PRD C6, FR-14)", () => {
  it("posts the creator to the campaign's invitations and returns the invitation", async () => {
    fetchMock.mockImplementation(async () => json(201, invitation));
    const result = await apiSource.applications.invite("c-1", "cr-1");
    expect(await sent()).toEqual({ method: "POST", path: "/api/v1/me/campaigns/c-1/invitations", auth: "Bearer token-1", body: { creatorId: "cr-1" } });
    expect(result).toEqual(invitation);
  });

  it.each([
    [403, "email_unverified"],
    [403, "review_pending"],
    [409, "already_applied"],
    [409, "invalid_state"],
    [404, "campaign_not_found"],
    [404, "profile_not_found"],
    [429, "invitation_limit"],
  ] as const)("reports %i %s by its code (FR-02, FR-03, NFR-05)", async (status, code) => {
    fetchMock.mockImplementation(async () => json(status, { status, code }));
    await expect(apiSource.applications.invite("c-1", "cr-1")).rejects.toMatchObject({ code });
  });
});

describe("applications.acceptInvitation (THE-17 AP-13, PRD C6, FR-14)", () => {
  const accepted = { ...invitation, state: "accepted", proposedPrice: 350_000, decidedAt: "2026-12-22T09:00:00Z", dealId: "d-2" };

  it("posts the price and returns the accepted invitation with the deal it opened (THE-18 D-03, FR-17)", async () => {
    fetchMock.mockImplementation(async () => json(200, accepted));
    const result = await apiSource.applications.acceptInvitation("a-2", { proposedPrice: 350_000 });
    expect(await sent()).toEqual({ method: "POST", path: "/api/v1/me/applications/a-2/accept-invitation", auth: "Bearer token-1", body: { proposedPrice: 350_000 } });
    expect(result).toEqual({ application: accepted, dealId: "d-2" });
  });

  it("sends no price when none is given, so the API takes the campaign's lower budget", async () => {
    fetchMock.mockImplementation(async () => json(200, { ...accepted, proposedPrice: 200_000 }));
    const result = await apiSource.applications.acceptInvitation("a-2");
    expect((await sent()).body).toEqual({});
    expect(result.application.proposedPrice).toBe(200_000);
  });

  it.each([
    [403, "email_unverified"],
    [409, "invalid_state"],
    [404, "application_not_found"],
  ] as const)("reports %i %s by its code", async (status, code) => {
    fetchMock.mockImplementation(async () => json(status, { status, code }));
    await expect(apiSource.applications.acceptInvitation("a-2")).rejects.toMatchObject({ code });
  });

  it("names the refused field of a validation problem", async () => {
    fetchMock.mockImplementation(async () => json(400, { status: 400, code: "validation_failed", fields: { proposedPrice: "Enter a price" } }));
    await expect(apiSource.applications.acceptInvitation("a-2", { proposedPrice: 0 })).rejects.toMatchObject({ code: "validation", details: { field: "proposedPrice" } });
  });
});

describe("applications.declineInvitation (THE-17 AP-13, PRD C6, FR-14)", () => {
  it("posts the decline and returns the declined invitation", async () => {
    const declined = { ...invitation, state: "declined", decidedAt: "2026-12-22T09:00:00Z" };
    fetchMock.mockImplementation(async () => json(200, declined));
    const result = await apiSource.applications.declineInvitation("a-2");
    expect(await sent()).toEqual({ method: "POST", path: "/api/v1/me/applications/a-2/decline-invitation", auth: "Bearer token-1", body: null });
    expect(result).toEqual(declined);
  });

  it("reports an invitation already answered and someone else's by their codes (FR-03)", async () => {
    fetchMock.mockImplementationOnce(async () => json(409, { status: 409, code: "invalid_state" }));
    await expect(apiSource.applications.declineInvitation("a-2")).rejects.toMatchObject({ code: "invalid_state" });
    fetchMock.mockImplementationOnce(async () => json(404, { status: 404, code: "application_not_found" }));
    await expect(apiSource.applications.declineInvitation("a-9")).rejects.toMatchObject({ code: "application_not_found" });
  });
});

describe("invitations on the lists (THE-17 AP-13, PRD C6)", () => {
  it("listMine reads the creator's invitations apart from their applications", async () => {
    fetchMock.mockImplementation(async () =>
      json(200, { invitations: [{ application: invitation, campaign, brand, dealState: null }], rows: [], counts: { all: 0, waiting: 0, shortlisted: 0, accepted: 0, rejected: 0, withdrawn: 0 } }),
    );
    const mine = await apiSource.applications.listMine();
    expect(mine.invitations).toEqual([{ application: invitation, campaign, brand, dealState: null }]);
    expect(mine.rows).toEqual([]);
  });

  it("listForCampaign asks for the Invited tab and reads the invited rows and the invited count", async () => {
    const card = { ...creatorCard, saved: true, invitedCampaignIds: ["c-1"] };
    fetchMock.mockImplementation(async () => json(200, { items: [{ application: invitation, creator: card }], total: 1, page: 1, pageSize: 5, pageCount: 1, counts: { ...counts, invited: 1 } }));
    const list = await apiSource.applications.listForCampaign("c-1", { tab: "invited" });
    expect((await sent()).path).toBe("/api/v1/me/campaigns/c-1/applications?tab=invited&sort=newest");
    expect(list.items).toEqual([{ application: invitation, creator: card }]);
    expect(list.counts.invited).toBe(1);
  });
});
