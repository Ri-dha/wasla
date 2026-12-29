import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { setAccessTokenSource } from "@/lib/api/client";
import { apiSource } from "../apiSource";

const ACCOUNT_ID = "5c0f7a10-0000-4000-8000-000000000031";
const PROFILE_ID = "3b1e0c9e-0000-4000-8000-000000000010";
const snapshot = {
  id: "8a44d1c2-0000-4000-8000-000000000041",
  accountId: ACCOUNT_ID,
  followers: 48_200,
  avgViews: 21_000,
  avgLikes: 1_980,
  avgComments: 119,
  engagementRate: 4.4,
  audienceByCountry: [{ label: "IQ", percent: 78 }, { label: "other", percent: 22 }],
  audienceByAge: [{ label: "18-24", percent: 40 }, { label: "25-34", percent: 60 }],
  takenAt: "2027-03-01T00:30:00Z",
};
const account = {
  id: ACCOUNT_ID,
  creatorId: PROFILE_ID,
  platform: "instagram",
  handle: "@noor.styles",
  status: "connected",
  connectedAt: "2027-01-12T09:00:00Z",
  lastSyncedAt: "2027-03-01T00:30:00Z",
  latest: snapshot,
  history: [{ month: "2027-02", followers: 47_100 }, { month: "2027-03", followers: 48_200 }],
  ageDays: 0,
  stale: false,
};

const fetchMock = vi.fn<(request: Request) => Promise<Response>>();
const json = (status: number, body: unknown) => new Response(JSON.stringify(body), { status, headers: { "Content-Type": status < 400 ? "application/json" : "application/problem+json" } });
const problem = (status: number, code: string) => json(status, { status, code, detail: code });

async function sent() {
  expect(fetchMock).toHaveBeenCalledTimes(1);
  const request = fetchMock.mock.calls[0][0];
  const text = await request.clone().text();
  const url = new URL(request.url);
  return { method: request.method, path: url.pathname + url.search, auth: request.headers.get("Authorization"), body: text ? JSON.parse(text) : null };
}

const codeOf = (promise: Promise<unknown>) => promise.then(() => null, (reason: { code?: string }) => reason.code);

beforeEach(() => {
  vi.stubGlobal("fetch", fetchMock);
  setAccessTokenSource(() => "token-1");
});

afterEach(() => {
  fetchMock.mockReset();
  vi.unstubAllGlobals();
  setAccessTokenSource(null);
});

describe("social.platforms (THE-24, FR-28)", () => {
  it("reads the connectable platforms without a token, so a signed-out page gets the same answer", async () => {
    fetchMock.mockImplementation(async () => json(200, { platforms: [{ platform: "instagram", simulated: true }, { platform: "tiktok", simulated: false }] }));
    expect(await apiSource.social.platforms()).toEqual([{ platform: "instagram", simulated: true }, { platform: "tiktok", simulated: false }]);
    expect(await sent()).toEqual({ method: "GET", path: "/api/v1/platforms", auth: null, body: null });
  });

  it("answers with none when no platform has an adapter", async () => {
    fetchMock.mockImplementation(async () => json(200, { platforms: [] }));
    expect(await apiSource.social.platforms()).toEqual([]);
  });
});

describe("social.list (THE-24 ST-07, FR-06)", () => {
  it("reads the creator's accounts with the latest snapshot, the monthly history, the age and the stale flag", async () => {
    const lost = { ...account, id: "acct-2", platform: "tiktok", status: "disconnected", lastSyncedAt: null, latest: { ...snapshot, audienceByCountry: null, audienceByAge: null }, history: [], ageDays: null };
    fetchMock.mockImplementation(async () => json(200, [account, lost]));
    const list = await apiSource.social.list();
    expect(await sent()).toEqual({ method: "GET", path: "/api/v1/me/social-accounts", auth: "Bearer token-1", body: null });
    expect(list[0]).toEqual(account);
    expect(list[1]).toMatchObject({ platform: "tiktok", status: "disconnected", lastSyncedAt: null, ageDays: null, history: [] });
    // TikTok shares no audience split: null, not an empty list.
    expect(list[1].latest).toMatchObject({ audienceByCountry: null, audienceByAge: null });
  });

  it("reads an account that was never synced, and reports a brand's 403 as not_allowed", async () => {
    fetchMock.mockImplementationOnce(async () => json(200, [{ id: ACCOUNT_ID, platform: "youtube", handle: "noor", status: "connected", connectedAt: "2027-01-12T09:00:00Z" }]));
    expect((await apiSource.social.list())[0]).toMatchObject({ platform: "youtube", latest: null, history: [], lastSyncedAt: null, ageDays: null, stale: false });

    fetchMock.mockImplementationOnce(async () => new Response(null, { status: 403 }));
    expect(await codeOf(apiSource.social.list())).toBe("not_allowed");
  });
});

describe("social.connect and reconnect (THE-24 ST-06, FR-28)", () => {
  it("connect asks the API to start and answers with the platform's sign-in address", async () => {
    fetchMock.mockImplementation(async () => json(200, { authorizeUrl: "https://platform.example/oauth?state=abc" }));
    expect(await apiSource.social.connect("tiktok", "ignored-by-the-api")).toEqual({ authorizeUrl: "https://platform.example/oauth?state=abc" });
    expect(await sent()).toEqual({ method: "POST", path: "/api/v1/me/social-accounts/tiktok/connect", auth: "Bearer token-1", body: null });
  });

  it.each(["already_connected", "platform_unavailable"])("connect reports %s by its code", async (code) => {
    fetchMock.mockImplementation(async () => problem(409, code));
    expect(await codeOf(apiSource.social.connect("instagram"))).toBe(code);
  });

  it("reconnect starts the same sign-in for the account", async () => {
    fetchMock.mockImplementation(async () => json(200, { authorizeUrl: "https://platform.example/oauth?state=def" }));
    expect(await apiSource.social.reconnect(ACCOUNT_ID)).toEqual({ authorizeUrl: "https://platform.example/oauth?state=def" });
    expect(await sent()).toMatchObject({ method: "POST", path: `/api/v1/me/social-accounts/${ACCOUNT_ID}/reconnect`, auth: "Bearer token-1" });
  });

  it("reconnect reports someone else's account as social_account_not_found", async () => {
    fetchMock.mockImplementation(async () => problem(404, "social_account_not_found"));
    expect(await codeOf(apiSource.social.reconnect(ACCOUNT_ID))).toBe("social_account_not_found");
  });
});

describe("social.completeConnect (THE-24 ST-06, FR-28)", () => {
  it("hands the code and the state the platform sent back to the API, signed in, and reads the account", async () => {
    fetchMock.mockImplementation(async () => json(200, account));
    expect(await apiSource.social.completeConnect("instagram", { code: "c0de", state: "st4te" })).toEqual(account);
    expect(await sent()).toEqual({ method: "POST", path: "/api/v1/social/callback/instagram", auth: "Bearer token-1", body: { code: "c0de", state: "st4te" } });
  });

  it.each(["invalid_state", "already_connected", "account_taken", "account_mismatch", "platform_unavailable"])("reports %s by its code", async (code) => {
    fetchMock.mockImplementation(async () => problem(409, code));
    expect(await codeOf(apiSource.social.completeConnect("instagram", { code: "c0de", state: "st4te" }))).toBe(code);
  });
});

describe("social.disconnect (THE-24 ST-06, FR-28)", () => {
  it("deletes the account by id", async () => {
    fetchMock.mockImplementation(async () => new Response(null, { status: 204 }));
    await apiSource.social.disconnect(ACCOUNT_ID);
    expect(await sent()).toEqual({ method: "DELETE", path: `/api/v1/me/social-accounts/${ACCOUNT_ID}`, auth: "Bearer token-1", body: null });
  });

  it("reports an account that is gone by its code", async () => {
    fetchMock.mockImplementation(async () => problem(404, "social_account_not_found"));
    expect(await codeOf(apiSource.social.disconnect(ACCOUNT_ID))).toBe("social_account_not_found");
  });
});

describe("social.sampleAccounts (THE-24 ST-03)", () => {
  it("reads the sample accounts of the development-only sign-in page", async () => {
    fetchMock.mockImplementation(async () =>
      json(200, { accounts: [{ key: "noor.styles", handle: "@noor.styles", followers: 48_200, behaviour: "ok" }, { key: "revoked.account", handle: "@revoked.account", followers: 9_000, behaviour: "token_refused" }] }),
    );
    expect(await apiSource.social.sampleAccounts("instagram")).toEqual([
      { key: "noor.styles", handle: "@noor.styles", followers: 48_200, behaviour: "ok" },
      { key: "revoked.account", handle: "@revoked.account", followers: 9_000, behaviour: "token_refused" },
    ]);
    expect(await sent()).toMatchObject({ method: "GET", path: "/api/v1/dev/fake-platforms/instagram/accounts", auth: "Bearer token-1" });
  });

  it("reports a platform that is not served by the sample adapter as platform_unavailable", async () => {
    fetchMock.mockImplementation(async () => problem(404, "platform_unavailable"));
    expect(await codeOf(apiSource.social.sampleAccounts("youtube"))).toBe("platform_unavailable");
  });
});
