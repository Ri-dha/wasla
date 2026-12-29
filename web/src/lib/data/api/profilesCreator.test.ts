import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { setAccessTokenSource } from "@/lib/api/client";
import { apiSource } from "../apiSource";

const PROFILE_ID = "3b1e0c9e-0000-4000-8000-000000000010";
const USER_ID = "7f1c0a52-0000-4000-8000-000000000001";
const RATE_ID = "9d2f4b11-0000-4000-8000-000000000020";
const photo = { id: "f-9", name: "me.png", contentType: "image/png", size: 2048, url: "/api/v1/public/files/f-9" };
const rateView = { id: RATE_ID, creatorId: PROFILE_ID, platform: "instagram", format: "reel", price: 250000, quantity: 1 };
const view = {
  profile: {
    id: PROFILE_ID,
    userId: USER_ID,
    displayName: "Ali Eats",
    personName: null,
    photo,
    bio: "Food in Baghdad",
    nicheIds: ["food", "restaurants"],
    country: "IQ",
    cityId: "baghdad",
    languageIds: ["ar", "en"],
    publicHandle: "ali-eats",
    publicProfileEnabled: true,
    createdAt: "2026-12-17T09:00:00Z",
  },
  accounts: [],
  rateCards: [rateView],
  verified: false,
  completeness: { percent: 60, missing: ["account", "rate_for_every_account"], platformsWithoutRate: ["tiktok", "youtube"] },
  viewer: null,
};
const fresh = { ...view, profile: { ...view.profile, photo: null, bio: "", nicheIds: [], cityId: null, languageIds: [] }, rateCards: [] };

const fetchMock = vi.fn<(request: Request) => Promise<Response>>();
const json = (status: number, body: unknown) => new Response(JSON.stringify(body), { status, headers: { "Content-Type": status < 400 ? "application/json" : "application/problem+json" } });
const answerWith = (status: number, body: unknown) => fetchMock.mockImplementation(async () => json(status, body));

/** The one request the call under test sent, with its JSON body read before the assertions. */
async function sent() {
  expect(fetchMock).toHaveBeenCalledTimes(1);
  const request = fetchMock.mock.calls[0][0];
  const text = await request.clone().text();
  return { request, method: request.method, path: new URL(request.url).pathname, body: text ? JSON.parse(text) : undefined };
}

const failure = (promise: Promise<unknown>) => promise.then(() => null, (reason: { code?: string; details?: unknown }) => ({ code: reason.code, details: reason.details }));

beforeEach(() => {
  vi.stubGlobal("fetch", fetchMock);
  setAccessTokenSource(() => "token-1");
});

afterEach(() => {
  fetchMock.mockReset();
  vi.unstubAllGlobals();
  setAccessTokenSource(null);
});

describe("creator profile (THE-13 P-09, FR-05)", () => {
  it("getCreator with no id reads the signed-in creator's own profile and maps every field", async () => {
    answerWith(200, view);
    const result = await apiSource.profiles.getCreator();
    const { method, path, request } = await sent();
    expect([method, path]).toEqual(["GET", "/api/v1/me/creator-profile"]);
    expect(request.headers.get("Authorization")).toBe("Bearer token-1");
    expect(result).toEqual({
      ...view,
      profile: { ...view.profile, personName: "" },
      rateCards: [rateView],
    });
  });

  it("getCreator maps the connected accounts with their latest snapshot and the verified mark (THE-24, FR-06, FR-07)", async () => {
    const latest = { id: "s-1", accountId: "acct-1", followers: 48200, avgViews: 21000, avgLikes: 1980, avgComments: 119, engagementRate: 4.4, audienceByCountry: [{ label: "IQ", percent: 78 }], audienceByAge: null, takenAt: "2027-03-01T00:30:00Z" };
    const account = { id: "acct-1", creatorId: PROFILE_ID, platform: "instagram", handle: "@ali.eats", status: "connected", connectedAt: "2027-01-12T09:00:00Z", lastSyncedAt: "2027-03-01T00:30:00Z", latest, history: [{ month: "2027-03", followers: 48200 }], ageDays: 0, stale: false };
    answerWith(200, { ...view, accounts: [account], verified: true, completeness: { percent: 80, missing: ["rate_for_every_account"], platformsWithoutRate: ["tiktok", "youtube"] } });
    const result = await apiSource.profiles.getCreator();
    expect(result.accounts).toEqual([account]);
    expect(result.verified).toBe(true);
    expect(result.completeness.missing).toEqual(["rate_for_every_account"]);
  });

  it("getCreator maps a new profile's empty values: no photo, no city, no accounts", async () => {
    answerWith(200, fresh);
    const result = await apiSource.profiles.getCreator();
    expect(result.profile).toMatchObject({ photo: null, bio: "", cityId: "", personName: "", nicheIds: [], languageIds: [] });
    expect(result.accounts).toEqual([]);
    expect(result.verified).toBe(false);
    expect(result.viewer).toBeNull();
  });

  it("getCreator with an id reads /creators/{id} and keeps the brand viewer's empty marks", async () => {
    answerWith(200, { ...view, viewer: { saved: false, invitedCampaignIds: [], unavailableCampaignIds: [] } });
    const result = await apiSource.profiles.getCreator(PROFILE_ID);
    const { method, path, request } = await sent();
    expect([method, path]).toEqual(["GET", `/api/v1/creators/${PROFILE_ID}`]);
    expect(request.headers.get("Authorization")).toBe("Bearer token-1");
    expect(result.viewer).toEqual({ saved: false, invitedCampaignIds: [], unavailableCampaignIds: [] });
  });

  it("getCreator reports a hidden or unknown profile as not_found", async () => {
    answerWith(404, { code: "profile_not_found" });
    expect(await failure(apiSource.profiles.getCreator(PROFILE_ID))).toMatchObject({ code: "not_found" });
  });

  it("updateCreator puts the fields with the photo's file id", async () => {
    answerWith(200, view);
    const input = { displayName: "Ali Eats", photo, bio: "Food in Baghdad", nicheIds: ["food", "restaurants"], country: "IQ", cityId: "baghdad", languageIds: ["ar", "en"] };
    const result = await apiSource.profiles.updateCreator(input);
    const { method, path, request, body } = await sent();
    expect([method, path]).toEqual(["PUT", "/api/v1/me/creator-profile"]);
    expect(request.headers.get("Authorization")).toBe("Bearer token-1");
    expect(body).toEqual({ displayName: "Ali Eats", photoFileId: "f-9", bio: "Food in Baghdad", nicheIds: ["food", "restaurants"], country: "IQ", cityId: "baghdad", languageIds: ["ar", "en"] });
    expect(result.profile.photo).toEqual(photo);
  });

  it("updateCreator sends no photo id and no city when they are empty", async () => {
    answerWith(200, fresh);
    await apiSource.profiles.updateCreator({ displayName: "Ali", photo: null, bio: "", nicheIds: ["food"], country: "IQ", cityId: "", languageIds: ["ar"] });
    const { body } = await sent();
    expect(body).toEqual({ displayName: "Ali", bio: "", nicheIds: ["food"], country: "IQ", languageIds: ["ar"] });
  });

  it("updateCreator names the refused field, and a file that is not the creator's photo", async () => {
    answerWith(400, { code: "validation_failed", fields: { nicheIds: "Choose 1 to 3 different niches" } });
    const input = { displayName: "Ali", photo, bio: "", nicheIds: [], country: "IQ", cityId: "", languageIds: ["ar"] };
    expect(await failure(apiSource.profiles.updateCreator(input))).toEqual({ code: "validation", details: { field: "nicheIds" } });
    answerWith(400, { code: "file_not_allowed" });
    expect(await failure(apiSource.profiles.updateCreator(input))).toMatchObject({ code: "file_not_allowed" });
  });
});

describe("public creator profile (THE-13 P-12, PRD A6)", () => {
  it("getPublicCreator reads /public/creators/{handle} without a token, even when signed in", async () => {
    answerWith(200, view);
    const result = await apiSource.profiles.getPublicCreator("ali-eats");
    const { method, path, request } = await sent();
    expect([method, path]).toEqual(["GET", "/api/v1/public/creators/ali-eats"]);
    expect(request.headers.has("Authorization")).toBe(false);
    expect(result.profile.publicHandle).toBe("ali-eats");
    expect(result.rateCards).toEqual([rateView]);
    expect(result.viewer).toBeNull();
  });

  it("getPublicCreator reports a link that is off, in review or unknown as not_found", async () => {
    answerWith(404, { code: "profile_not_found" });
    expect(await failure(apiSource.profiles.getPublicCreator("nobody"))).toMatchObject({ code: "not_found" });
  });

  it("setPublicProfile puts the switch and returns the updated profile", async () => {
    answerWith(200, { ...view, profile: { ...view.profile, publicProfileEnabled: false } });
    const result = await apiSource.profiles.setPublicProfile(false);
    const { method, path, request, body } = await sent();
    expect([method, path]).toEqual(["PUT", "/api/v1/me/creator-profile/public-link"]);
    expect(request.headers.get("Authorization")).toBe("Bearer token-1");
    expect(body).toEqual({ enabled: false });
    expect(result.profile.publicProfileEnabled).toBe(false);
  });
});

describe("rate card (THE-13 P-10, FR-05)", () => {
  it("listRateCards reads the signed-in creator's rates", async () => {
    answerWith(200, [rateView, { ...rateView, id: "r-2", format: "story", price: 90000, quantity: 3 }]);
    const rates = await apiSource.profiles.listRateCards();
    const { method, path, request } = await sent();
    expect([method, path]).toEqual(["GET", "/api/v1/me/rate-cards"]);
    expect(request.headers.get("Authorization")).toBe("Bearer token-1");
    expect(rates).toEqual([rateView, { id: "r-2", creatorId: PROFILE_ID, platform: "instagram", format: "story", price: 90000, quantity: 3 }]);
  });

  it("addRateCard posts platform, format and price", async () => {
    answerWith(201, rateView);
    const rate = await apiSource.profiles.addRateCard({ platform: "instagram", format: "reel", price: 250000 });
    const { method, path, body } = await sent();
    expect([method, path]).toEqual(["POST", "/api/v1/me/rate-cards"]);
    expect(body).toEqual({ platform: "instagram", format: "reel", price: 250000 });
    expect(rate).toEqual(rateView);
  });

  it("addRateCard reports a second rate for one platform and format as validation on 'format'", async () => {
    answerWith(400, { code: "validation_failed", fields: { format: "You already have a rate for this platform and format" } });
    expect(await failure(apiSource.profiles.addRateCard({ platform: "instagram", format: "reel", price: 1000 }))).toEqual({ code: "validation", details: { field: "format" } });
  });

  it("updateRateCard puts the rate by id, with the quantity when given", async () => {
    answerWith(200, { ...rateView, platform: "tiktok", format: "video", price: 300000, quantity: 2 });
    const rate = await apiSource.profiles.updateRateCard(RATE_ID, { platform: "tiktok", format: "video", price: 300000, quantity: 2 });
    const { method, path, body } = await sent();
    expect([method, path]).toEqual(["PUT", `/api/v1/me/rate-cards/${RATE_ID}`]);
    expect(body).toEqual({ platform: "tiktok", format: "video", price: 300000, quantity: 2 });
    expect(rate).toMatchObject({ id: RATE_ID, platform: "tiktok", format: "video", price: 300000, quantity: 2 });
  });

  it("updateRateCard passes rate_card_not_found through for someone else's rate", async () => {
    answerWith(404, { code: "rate_card_not_found" });
    expect(await failure(apiSource.profiles.updateRateCard(RATE_ID, { platform: "tiktok", format: "video", price: 1 }))).toMatchObject({ code: "rate_card_not_found" });
  });

  it("removeRateCard deletes the rate by id and resolves on 204", async () => {
    fetchMock.mockImplementation(async () => new Response(null, { status: 204 }));
    await expect(apiSource.profiles.removeRateCard(RATE_ID)).resolves.toBeUndefined();
    const { method, path, request } = await sent();
    expect([method, path]).toEqual(["DELETE", `/api/v1/me/rate-cards/${RATE_ID}`]);
    expect(request.headers.get("Authorization")).toBe("Bearer token-1");
  });
});
