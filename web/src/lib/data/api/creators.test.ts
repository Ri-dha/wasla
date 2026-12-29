import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { setAccessTokenSource } from "@/lib/api/client";
import { apiSource } from "../apiSource";

const card = {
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
  saved: true,
  invitedCampaignIds: ["c-1"],
  joinedAt: "2026-11-01T09:00:00Z",
};

const fetchMock = vi.fn<(request: Request) => Promise<Response>>();
const json = (status: number, body: unknown) => new Response(JSON.stringify(body), { status, headers: { "Content-Type": status < 400 ? "application/json" : "application/problem+json" } });
const noContent = () => new Response(null, { status: 204 });

async function sent() {
  expect(fetchMock).toHaveBeenCalledTimes(1);
  const request = fetchMock.mock.calls[0][0];
  const url = new URL(request.url);
  return { method: request.method, path: url.pathname + url.search, auth: request.headers.get("Authorization") };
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

describe("creators.search (THE-17 S-04, PRD S1, FR-15)", () => {
  it("sends the text, niche, country, language, price, saved and paging filters and reads the page of cards", async () => {
    fetchMock.mockImplementation(async () => json(200, { items: [card], total: 13, page: 2, pageSize: 6, pageCount: 3 }));
    const page = await apiSource.creators.search({ text: " ali ", nicheId: "food", country: "IQ", languageId: "ar", priceMax: 200_000, savedOnly: true, page: 2, pageSize: 6 });
    expect(await sent()).toEqual({
      method: "GET",
      path: "/api/v1/creators?text=ali&niche=food&country=IQ&language=ar&priceMax=200000&saved=true&page=2&pageSize=6",
      auth: "Bearer token-1",
    });
    expect(page).toEqual({ items: [card], total: 13, page: 2, pageSize: 6, pageCount: 3 });
  });

  it("sends the platform, follower and engagement filters and the sort (THE-24 ST-09, FR-15)", async () => {
    fetchMock.mockImplementation(async () => json(200, { items: [], total: 0, page: 1, pageSize: 12, pageCount: 1 }));
    const page = await apiSource.creators.search({ platform: "instagram", followersMin: 1000, followersMax: 5000, engagementMin: 3.5, sort: "engagement" });
    expect((await sent()).path).toBe("/api/v1/creators?platform=instagram&followersMin=1000&followersMax=5000&engagementMin=3.5&sort=engagement");
    expect(page).toEqual({ items: [], total: 0, page: 1, pageSize: 12, pageCount: 1 });
  });

  it("reads a verified card with its connected accounts and the primary one (THE-24 ST-09, FR-16)", async () => {
    const instagram = { platform: "instagram", handle: "@ali.eats", followers: 48_200, engagementRate: 4.6, avgViews: 21_000, lastSyncedAt: "2027-03-01T03:30:00Z", ageDays: 0, stale: false };
    const tiktok = { platform: "tiktok", handle: "@ali.eats", followers: 9_100, engagementRate: 8.1, avgViews: 30_500, lastSyncedAt: "2027-02-18T03:30:00Z", ageDays: 11, stale: true };
    fetchMock.mockImplementation(async () => json(200, { items: [{ ...card, verified: true, accounts: [instagram, tiktok], primary: instagram }], total: 1, page: 1, pageSize: 12, pageCount: 1 }));
    const { items } = await apiSource.creators.search({ sort: "followers" });
    expect((await sent()).path).toBe("/api/v1/creators?sort=followers");
    expect(items[0]).toMatchObject({ verified: true, accounts: [instagram, tiktok], primary: instagram });
  });

  it("reads a card with no photo, no rate and nothing saved", async () => {
    fetchMock.mockImplementation(async () => json(200, { items: [{ id: "cr-2", displayName: "Sara", joinedAt: "2026-11-02T09:00:00Z" }], total: 1, page: 1, pageSize: 12, pageCount: 1 }));
    const { items } = await apiSource.creators.search();
    expect(items[0]).toMatchObject({ id: "cr-2", publicHandle: null, photo: null, startingRate: null, saved: false, invitedCampaignIds: [], verified: false, primary: null });
  });

  it("reports a creator's 403 as not_allowed and a refused price by its field (FR-03)", async () => {
    fetchMock.mockImplementationOnce(async () => new Response(null, { status: 403 }));
    await expect(apiSource.creators.search()).rejects.toMatchObject({ code: "not_allowed" });
    fetchMock.mockImplementationOnce(async () => json(400, { status: 400, code: "validation_failed", fields: { priceMax: "Enter a price" } }));
    await expect(apiSource.creators.search({ priceMax: -1 })).rejects.toMatchObject({ code: "validation", details: { field: "priceMax" } });
  });
});

describe("creators.save and unsave (THE-17 S-06, PRD S3)", () => {
  it("puts the creator on the saved list", async () => {
    fetchMock.mockImplementation(async () => noContent());
    await expect(apiSource.creators.save("cr-1")).resolves.toBeUndefined();
    expect(await sent()).toEqual({ method: "PUT", path: "/api/v1/me/saved-creators/cr-1", auth: "Bearer token-1" });
  });

  it("takes the creator off the saved list", async () => {
    fetchMock.mockImplementation(async () => noContent());
    await expect(apiSource.creators.unsave("cr-1")).resolves.toBeUndefined();
    expect(await sent()).toEqual({ method: "DELETE", path: "/api/v1/me/saved-creators/cr-1", auth: "Bearer token-1" });
  });

  it("reports a creator who cannot be saved by the code (FR-16)", async () => {
    fetchMock.mockImplementation(async () => json(404, { status: 404, code: "profile_not_found" }));
    await expect(apiSource.creators.save("cr-9")).rejects.toMatchObject({ code: "profile_not_found" });
  });
});

describe("creators.listSaved (THE-17 S-06, PRD S3)", () => {
  it("reads the brand's saved creators as cards", async () => {
    fetchMock.mockImplementation(async () => json(200, [card]));
    const saved = await apiSource.creators.listSaved();
    expect(await sent()).toEqual({ method: "GET", path: "/api/v1/me/saved-creators", auth: "Bearer token-1" });
    expect(saved).toEqual([card]);
  });

  it("reports a signed-out call as not_signed_in", async () => {
    fetchMock.mockImplementation(async () => new Response(null, { status: 401 }));
    await expect(apiSource.creators.listSaved()).rejects.toMatchObject({ code: "not_signed_in" });
  });
});
