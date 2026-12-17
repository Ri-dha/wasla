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
