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
});

describe("applications for brands and invitations", () => {
  it("are not on the API yet (THE-16, THE-17)", async () => {
    await expect(apiSource.applications.listForCampaign("c-1")).rejects.toMatchObject({ code: "not_implemented" });
    await expect(apiSource.applications.shortlist("a-1")).rejects.toMatchObject({ code: "not_implemented" });
    await expect(apiSource.applications.accept("a-1")).rejects.toMatchObject({ code: "not_implemented" });
    await expect(apiSource.applications.reject("a-1")).rejects.toMatchObject({ code: "not_implemented" });
    await expect(apiSource.applications.invite("c-1", "cr-1")).rejects.toMatchObject({ code: "not_implemented" });
    await expect(apiSource.applications.acceptInvitation("a-1")).rejects.toMatchObject({ code: "not_implemented" });
    await expect(apiSource.applications.declineInvitation("a-1")).rejects.toMatchObject({ code: "not_implemented" });
    expect(fetchMock).not.toHaveBeenCalled();
  });
});
