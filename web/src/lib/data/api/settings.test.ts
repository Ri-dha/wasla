import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { setAccessTokenSource } from "@/lib/api/client";
import { apiSource } from "../apiSource";

const me = {
  id: "u-1",
  email: "ali@example.com",
  displayName: "Ali Eats",
  role: "CREATOR",
  locale: "ckb",
  emailVerified: true,
  reviewStatus: "approved",
  createdAt: "2026-11-01T09:00:00Z",
  passwordChangedAt: "2026-12-20T10:00:00Z",
  pendingEmail: null,
};

const fetchMock = vi.fn<(request: Request) => Promise<Response>>();
const json = (status: number, body: unknown) => new Response(JSON.stringify(body), { status, headers: { "Content-Type": status < 400 ? "application/json" : "application/problem+json" } });
const empty = () => new Response(null, { status: 204 });
const problem = (status: number, code: string, fields?: Record<string, string>) => json(status, { status, code, ...(fields ? { fields } : {}) });

async function sent(call = 0) {
  const [request] = fetchMock.mock.calls[call];
  const url = new URL(request.url);
  const text = await request.clone().text();
  return { method: request.method, path: url.pathname + url.search, auth: request.headers.get("Authorization"), body: text ? JSON.parse(text) : null };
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

describe("settings on the API (THE-38 N-08, FR-30)", () => {
  it("saves the language and answers the account, with the password date and no pending address", async () => {
    fetchMock.mockImplementation(async () => json(200, me));
    const user = await apiSource.settings.setLanguage("ckb");
    expect(user).toMatchObject({ id: "u-1", locale: "ckb", createdAt: me.createdAt, passwordChangedAt: me.passwordChangedAt, pendingEmail: null });
    expect(await sent()).toEqual({ method: "PUT", path: "/api/v1/me/locale", auth: "Bearer token-1", body: { locale: "ckb" } });
  });

  it("changes the password with the current one; a wrong one is wrong_credentials", async () => {
    fetchMock.mockImplementation(async () => json(200, me));
    await apiSource.settings.changePassword({ current: "old password", next: "a brand new password" });
    expect(await sent()).toEqual({
      method: "POST",
      path: "/api/v1/me/password",
      auth: "Bearer token-1",
      body: { currentPassword: "old password", newPassword: "a brand new password" },
    });

    fetchMock.mockImplementation(async () => problem(403, "invalid_credentials"));
    expect(await codeOf(apiSource.settings.changePassword({ current: "nope", next: "a brand new password" }))).toBe("wrong_credentials");
    fetchMock.mockImplementation(async () => problem(400, "validation_failed", { newPassword: "size must be between 8 and 128" }));
    expect(await codeOf(apiSource.settings.changePassword({ current: "old password", next: "short" }))).toBe("validation");
  });

  it("asks for a new email with the password: the answer keeps the old address and shows the pending one", async () => {
    fetchMock.mockImplementation(async () => json(200, { ...me, pendingEmail: "new@example.com" }));
    const user = await apiSource.settings.changeEmail({ email: " new@example.com ", password: "my password" });
    expect(user).toMatchObject({ email: "ali@example.com", pendingEmail: "new@example.com" });
    expect(await sent()).toEqual({ method: "POST", path: "/api/v1/me/email", auth: "Bearer token-1", body: { email: "new@example.com", password: "my password" } });

    fetchMock.mockImplementation(async () => problem(409, "email_taken"));
    expect(await codeOf(apiSource.settings.changeEmail({ email: "taken@example.com", password: "my password" }))).toBe("email_taken");
    fetchMock.mockImplementation(async () => problem(403, "invalid_credentials"));
    expect(await codeOf(apiSource.settings.changeEmail({ email: "new@example.com", password: "nope" }))).toBe("wrong_credentials");
  });

  it("uses the emailed link without a session; a used or expired one is invalid_token", async () => {
    setAccessTokenSource(null);
    fetchMock.mockImplementation(async () => json(200, { ...me, email: "new@example.com" }));
    expect(await apiSource.settings.confirmEmailChange("tok-1")).toMatchObject({ email: "new@example.com", pendingEmail: null });
    expect(await sent()).toEqual({ method: "POST", path: "/api/v1/auth/confirm-email-change", auth: null, body: { token: "tok-1" } });

    fetchMock.mockImplementation(async () => problem(400, "invalid_token"));
    expect(await codeOf(apiSource.settings.confirmEmailChange("tok-1"))).toBe("invalid_token");
    fetchMock.mockImplementation(async () => problem(409, "email_taken"));
    expect(await codeOf(apiSource.settings.confirmEmailChange("tok-2"))).toBe("email_taken");
  });
});

describe("export and delete on the API (THE-38 N-10, N-11, NFR-06)", () => {
  it("downloads the export as a JSON file the page can save", async () => {
    const createObjectURL = vi.fn<(blob: Blob) => string>(() => "blob:export-1");
    vi.stubGlobal("URL", Object.assign(URL, { createObjectURL }));
    fetchMock.mockImplementation(
      async () => new Response(JSON.stringify({ account: { email: "ali@example.com" } }), { status: 200, headers: { "Content-Type": "application/json", "Content-Disposition": 'attachment; filename="wasla-my-data.json"' } }),
    );

    const file = await apiSource.settings.exportMyData();

    expect(file).toMatchObject({ name: "wasla-my-data.json", contentType: "application/json", url: "blob:export-1" });
    expect(file.size).toBeGreaterThan(0);
    expect(JSON.parse(await createObjectURL.mock.calls[0][0].text())).toEqual({ account: { email: "ali@example.com" } });
    expect(await sent()).toEqual({ method: "GET", path: "/api/v1/me/export", auth: "Bearer token-1", body: null });

    fetchMock.mockImplementation(async () => problem(429, "rate_limited"));
    expect(await codeOf(apiSource.settings.exportMyData())).toBe("rate_limited");
  });

  it("reads what deleting would close", async () => {
    fetchMock.mockImplementation(async () => json(200, { activeDeals: 0, openCampaigns: 2, draftCampaigns: 1, applicantsToReject: 3, invitationsToWithdraw: 1, applicationsToWithdraw: 0, invitationsToDecline: 0 }));
    expect(await apiSource.settings.deletePreview()).toEqual({ activeDeals: 0, openCampaigns: 2, draftCampaigns: 1, applicantsToReject: 3, invitationsToWithdraw: 1, applicationsToWithdraw: 0, invitationsToDecline: 0 });
    expect(await sent()).toEqual({ method: "GET", path: "/api/v1/me/delete-preview", auth: "Bearer token-1", body: null });
  });

  it("deletes the account with the password; deals in progress and a wrong password refuse it", async () => {
    fetchMock.mockImplementation(async () => empty());
    await apiSource.settings.deleteAccount("my password");
    expect(await sent()).toEqual({ method: "POST", path: "/api/v1/me/delete", auth: "Bearer token-1", body: { password: "my password" } });

    fetchMock.mockImplementation(async () => problem(409, "active_deals"));
    expect(await codeOf(apiSource.settings.deleteAccount("my password"))).toBe("active_deals");
    fetchMock.mockImplementation(async () => problem(403, "invalid_credentials"));
    expect(await codeOf(apiSource.settings.deleteAccount("nope"))).toBe("wrong_credentials");
    fetchMock.mockImplementation(async () => problem(403, "not_allowed"));
    expect(await codeOf(apiSource.settings.deleteAccount("my password"))).toBe("not_allowed");
  });
});
