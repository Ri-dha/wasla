import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { setAccessTokenSource } from "@/lib/api/client";
import { apiSource } from "../apiSource";
import type { CampaignInput } from "../types";

const view = {
  id: "c-1",
  brandId: "b-1",
  title: "Eid sweets box",
  summary: "Open the box on camera.",
  brief: "Open the box on camera. Show every piece.",
  requirements: ["One reel"],
  platforms: ["instagram", "tiktok"],
  deliverableTypes: ["reel", "video"],
  budgetMin: 200_000,
  budgetMax: 400_000,
  nicheIds: ["food"],
  targetCountry: "IQ",
  followerMin: 10_000,
  applicationDeadline: "2027-03-20",
  contentDueDate: "2027-03-30",
  state: "open",
  createdAt: "2026-12-17T09:00:00Z",
  publishedAt: "2026-12-17T10:00:00Z",
  closedAt: null,
};
const bareDraft = { id: "c-2", brandId: "b-1", title: "Only a title", summary: "", brief: "", state: "draft", createdAt: "2026-12-17T09:00:00Z", budgetMin: null, budgetMax: null, applicationDeadline: null, contentDueDate: null, publishedAt: null, closedAt: null };
const noCounts = { applicants: 0, newApplicants: 0, newVerifiedApplicants: 0, shortlisted: 0, invited: 0, rejected: 0, deals: 0, dealsInProgress: 0 };
const brandView = { id: "b-1", userId: "u-1", name: "Zain Cafe", contactName: "", logo: null, website: "", industryId: "", country: "IQ", cityId: "", description: "", createdAt: "2026-12-01T09:00:00Z" };
const input: CampaignInput = {
  title: "Eid sweets box",
  summary: "Open the box on camera.",
  brief: "Open the box on camera. Show every piece.",
  requirements: ["One reel"],
  platforms: ["instagram", "tiktok"],
  deliverableTypes: ["reel", "video"],
  budgetMin: 200_000,
  budgetMax: 400_000,
  nicheIds: ["food"],
  targetCountry: "IQ",
  followerMin: 10_000,
  applicationDeadline: "2027-03-20",
  contentDueDate: "2027-03-30",
};

const fetchMock = vi.fn<(request: Request) => Promise<Response>>();
const json = (status: number, body: unknown) => new Response(JSON.stringify(body), { status, headers: { "Content-Type": status < 400 ? "application/json" : "application/problem+json" } });

/** The one request the call under test sent; the body is read before the call resolves. */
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

describe("campaigns.listMine (THE-14 C-06, PRD C2)", () => {
  it("reads every campaign with its counts and the count per state", async () => {
    fetchMock.mockImplementation(async () => json(200, { rows: [{ campaign: view, counts: noCounts }, { campaign: bareDraft, counts: noCounts }], countsByState: { draft: 1, open: 1, closed: 0, completed: 0, all: 2 } }));
    const list = await apiSource.campaigns.listMine();
    expect(await sent()).toEqual({ method: "GET", path: "/api/v1/me/campaigns", auth: "Bearer token-1", body: null });
    expect(list.countsByState).toEqual({ draft: 1, open: 1, closed: 0, completed: 0, all: 2 });
    expect(list.rows[0]).toEqual({ campaign: view, counts: noCounts });
    expect(list.rows[1].campaign).toEqual({ ...bareDraft, requirements: [], platforms: [], deliverableTypes: [], nicheIds: [], targetCountry: "IQ", followerMin: 0 });
  });

  it("asks for one state", async () => {
    fetchMock.mockImplementation(async () => json(200, { rows: [], countsByState: { draft: 0, open: 0, closed: 0, completed: 0, all: 0 } }));
    const list = await apiSource.campaigns.listMine("draft");
    expect((await sent()).path).toBe("/api/v1/me/campaigns?state=draft");
    expect(list.rows).toEqual([]);
  });

  it("reports a creator's 403 as not_allowed", async () => {
    fetchMock.mockImplementation(async () => new Response(null, { status: 403 }));
    await expect(apiSource.campaigns.listMine()).rejects.toMatchObject({ name: "DataError", code: "not_allowed" });
  });
});

describe("campaigns.get (THE-14 C-05, FR-03)", () => {
  it("reads a campaign with its brand and counts; the creator's fields stay empty", async () => {
    fetchMock.mockImplementation(async () => json(200, { campaign: view, brand: brandView, counts: noCounts, myApplication: null, eligible: false, closesInDays: null, applyAs: null }));
    const detail = await apiSource.campaigns.get("c-1");
    expect(await sent()).toEqual({ method: "GET", path: "/api/v1/campaigns/c-1", auth: "Bearer token-1", body: null });
    expect(detail).toEqual({ campaign: view, brand: brandView, counts: noCounts, myApplication: null, eligible: false, closesInDays: null, applyAs: null });
  });

  it("reports someone else's campaign as campaign_not_found", async () => {
    fetchMock.mockImplementation(async () => json(404, { status: 404, code: "campaign_not_found" }));
    await expect(apiSource.campaigns.get("c-9")).rejects.toMatchObject({ code: "campaign_not_found" });
  });
});

describe("campaigns.create (THE-14 C-07, FR-08)", () => {
  it("sends every field and returns the draft", async () => {
    fetchMock.mockImplementation(async () => json(201, { ...view, state: "draft", publishedAt: null }));
    const campaign = await apiSource.campaigns.create(input);
    expect(await sent()).toEqual({ method: "POST", path: "/api/v1/me/campaigns", auth: "Bearer token-1", body: input });
    expect(campaign).toMatchObject({ id: "c-1", state: "draft", budgetMin: 200_000, publishedAt: null });
  });

  it("leaves out what a draft has not set", async () => {
    fetchMock.mockImplementation(async () => json(201, bareDraft));
    const campaign = await apiSource.campaigns.create({ title: "Only a title", brief: "", platforms: [], deliverableTypes: [], budgetMin: null, budgetMax: null, nicheIds: [], targetCountry: "IQ", followerMin: 0, applicationDeadline: null, contentDueDate: null });
    expect((await sent()).body).toEqual({ title: "Only a title", brief: "", requirements: [], platforms: [], deliverableTypes: [], nicheIds: [], targetCountry: "IQ", followerMin: 0 });
    expect(campaign).toMatchObject({ budgetMin: null, budgetMax: null, applicationDeadline: null, contentDueDate: null });
  });

  it("names the refused field of a validation problem", async () => {
    fetchMock.mockImplementation(async () => json(400, { status: 400, code: "validation_failed", fields: { title: "Give the campaign a title" } }));
    await expect(apiSource.campaigns.create(input)).rejects.toMatchObject({ code: "validation", details: { field: "title" } });
  });
});

describe("campaigns.update (THE-14 C-07, PRD C1)", () => {
  it("saves the campaign by id", async () => {
    fetchMock.mockImplementation(async () => json(200, view));
    const campaign = await apiSource.campaigns.update("c-1", input);
    expect(await sent()).toEqual({ method: "PUT", path: "/api/v1/me/campaigns/c-1", auth: "Bearer token-1", body: input });
    expect(campaign).toEqual(view);
  });

  it("names the locked field an open campaign refused to change", async () => {
    fetchMock.mockImplementation(async () => json(409, { status: 409, code: "invalid_state", fields: { budgetMin: "This cannot change once the campaign is open" } }));
    await expect(apiSource.campaigns.update("c-1", input)).rejects.toMatchObject({ code: "invalid_state", details: { field: "budgetMin" } });
  });
});

describe("campaigns.publish (THE-14 C-07, FR-02, FR-08)", () => {
  it("publishes the draft", async () => {
    fetchMock.mockImplementation(async () => json(200, view));
    const campaign = await apiSource.campaigns.publish("c-1");
    expect(await sent()).toEqual({ method: "POST", path: "/api/v1/me/campaigns/c-1/publish", auth: "Bearer token-1", body: null });
    expect(campaign.state).toBe("open");
  });

  it.each(["email_unverified", "review_pending", "review_rejected", "account_suspended"])("passes the gate's %s through", async (code) => {
    fetchMock.mockImplementation(async () => json(403, { status: 403, code }));
    await expect(apiSource.campaigns.publish("c-1")).rejects.toMatchObject({ code });
  });

  it("lists every missing field", async () => {
    fetchMock.mockImplementation(async () => json(400, { status: 400, code: "validation_failed", fields: { brief: "Write the brief", platforms: "Choose", budgetMin: "Enter" } }));
    await expect(apiSource.campaigns.publish("c-2")).rejects.toMatchObject({ code: "validation", details: { field: "brief", fields: "brief,platforms,budgetMin" } });
  });
});

describe("campaigns.close (THE-14 C-06, FR-09)", () => {
  it("closes an open campaign", async () => {
    fetchMock.mockImplementation(async () => json(200, { ...view, state: "closed", closedAt: "2026-12-18T09:00:00Z" }));
    const campaign = await apiSource.campaigns.close("c-1");
    expect(await sent()).toEqual({ method: "POST", path: "/api/v1/me/campaigns/c-1/close", auth: "Bearer token-1", body: null });
    expect(campaign).toMatchObject({ state: "closed", closedAt: "2026-12-18T09:00:00Z" });
  });

  it("reports a campaign that is not open as invalid_state", async () => {
    fetchMock.mockImplementation(async () => json(409, { status: 409, code: "invalid_state" }));
    await expect(apiSource.campaigns.close("c-1")).rejects.toMatchObject({ code: "invalid_state", details: {} });
  });
});

describe("campaigns.deleteDraft (THE-14 C-07, FR-08)", () => {
  it("deletes the draft and returns nothing", async () => {
    fetchMock.mockImplementation(async () => new Response(null, { status: 204 }));
    await expect(apiSource.campaigns.deleteDraft("c-2")).resolves.toBeUndefined();
    expect(await sent()).toEqual({ method: "DELETE", path: "/api/v1/me/campaigns/c-2", auth: "Bearer token-1", body: null });
  });

  it("reports a campaign that is not a draft as invalid_state", async () => {
    fetchMock.mockImplementation(async () => json(409, { status: 409, code: "invalid_state" }));
    await expect(apiSource.campaigns.deleteDraft("c-1")).rejects.toMatchObject({ code: "invalid_state" });
  });
});

describe("campaigns.browse", () => {
  it("is not on the API yet (THE-15)", async () => {
    await expect(apiSource.campaigns.browse()).rejects.toMatchObject({ code: "not_implemented" });
    expect(fetchMock).not.toHaveBeenCalled();
  });
});
