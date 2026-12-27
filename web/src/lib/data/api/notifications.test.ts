import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { setAccessTokenSource } from "@/lib/api/client";
import { apiSource } from "../apiSource";

const applied = {
  id: "n-2",
  userId: "u-1",
  kind: "application_received",
  topic: "applications",
  createdAt: "2027-01-08T09:00:00Z",
  readAt: null,
  actorName: "Ali Eats",
  campaignId: "c-1",
  campaignTitle: "Eid sweets box",
  dealId: null,
  applicationId: "a-1",
  paymentId: null,
  deliverableId: null,
  amount: null,
  count: null,
  detail: null,
  target: { type: "applicants", id: "c-1", tab: null },
};
const marked = {
  ...applied,
  id: "n-1",
  kind: "payment_marked_paid",
  topic: "payments",
  readAt: "2027-01-07T10:00:00Z",
  actorName: "Zain Cafe",
  dealId: "d-1",
  applicationId: null,
  paymentId: "p-1",
  amount: 125000,
  detail: "2027-01-21",
  target: { type: "deal", id: "d-1", tab: "work" },
};

const fetchMock = vi.fn<(request: Request) => Promise<Response>>();
const json = (status: number, body: unknown) => new Response(JSON.stringify(body), { status, headers: { "Content-Type": status < 400 ? "application/json" : "application/problem+json" } });
const empty = () => new Response(null, { status: 204 });

async function sent() {
  const [request] = fetchMock.mock.calls[0];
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

describe("notifications.list (THE-22 N-04, FR-30)", () => {
  it("reads a page newest first and maps each notice with where it leads", async () => {
    fetchMock.mockImplementation(async () => json(200, { items: [applied, marked], page: 2, pageSize: 8, total: 10, pageCount: 2, unread: 1 }));
    const page = await apiSource.notifications.list({ page: 2, pageSize: 8 });
    expect(await sent()).toEqual({ method: "GET", path: "/api/v1/me/notifications?page=2&pageSize=8", auth: "Bearer token-1", body: null });
    expect(page).toMatchObject({ page: 2, pageSize: 8, total: 10, pageCount: 2 });
    expect(page.items[0]).toEqual({
      id: "n-2",
      userId: "u-1",
      kind: "application_received",
      topic: "applications",
      createdAt: "2027-01-08T09:00:00Z",
      readAt: null,
      actorName: "Ali Eats",
      campaignId: "c-1",
      campaignTitle: "Eid sweets box",
      dealId: null,
      amount: null,
      count: null,
      detail: null,
      target: { type: "applicants", id: "c-1" },
    });
    expect(page.items[1]).toMatchObject({ kind: "payment_marked_paid", amount: 125000, detail: "2027-01-21", readAt: "2027-01-07T10:00:00Z", target: { type: "deal", id: "d-1", tab: "work" } });
  });

  it("asks for the first page when none is named, and keeps a target it does not know", async () => {
    fetchMock.mockImplementation(async () => json(200, { items: [{ ...applied, kind: "new_kind", target: { type: "notifications", id: null, tab: null } }, { ...applied, target: { type: "payments", id: null, tab: null } }], page: 1, pageSize: 20, total: 2, pageCount: 1, unread: 2 }));
    const page = await apiSource.notifications.list();
    expect((await sent()).path).toBe("/api/v1/me/notifications");
    expect(page.items.map((n) => n.target)).toEqual([{ type: "notifications" }, { type: "payments" }]);
  });

  it("reads where a dispute's notice leads an admin and where a closed campaign's leads its brand (THE-23)", async () => {
    const raised = { ...applied, kind: "dispute_raised", topic: "account", dealId: "d-1", target: { type: "admin_deal", id: "d-1", tab: null } };
    const closed = { ...applied, kind: "campaign_closed_by_admin", detail: "The brief asks for ID numbers.", target: { type: "campaign", id: "c-1", tab: null } };
    fetchMock.mockImplementation(async () => json(200, { items: [raised, closed], page: 1, pageSize: 20, total: 2, pageCount: 1, unread: 2 }));
    const page = await apiSource.notifications.list();
    expect(page.items.map((n) => [n.kind, n.topic, n.target])).toEqual([
      ["dispute_raised", "account", { type: "admin_deal", id: "d-1" }],
      ["campaign_closed_by_admin", "applications", { type: "campaign", id: "c-1" }],
    ]);
    expect(page.items[1].detail).toBe("The brief asks for ID numbers.");
  });

  it("reports a signed-out caller", async () => {
    fetchMock.mockImplementation(async () => new Response(null, { status: 401 }));
    expect(await codeOf(apiSource.notifications.list())).toBe("not_signed_in");
  });
});

describe("notifications.unreadCount (THE-22 N-04, N-05)", () => {
  it("reads the bell's count", async () => {
    fetchMock.mockImplementation(async () => json(200, { count: 4 }));
    expect(await apiSource.notifications.unreadCount()).toBe(4);
    expect(await sent()).toEqual({ method: "GET", path: "/api/v1/me/notifications/unread-count", auth: "Bearer token-1", body: null });
  });
});

describe("notifications.markRead (THE-22 N-04)", () => {
  it("marks one notice read", async () => {
    fetchMock.mockImplementation(async () => empty());
    await expect(apiSource.notifications.markRead("n-2")).resolves.toBeUndefined();
    expect(await sent()).toEqual({ method: "POST", path: "/api/v1/me/notifications/n-2/read", auth: "Bearer token-1", body: null });
  });

  it("reports someone else's notice as not found (NFR-03)", async () => {
    fetchMock.mockImplementation(async () => json(404, { code: "not_found" }));
    expect(await codeOf(apiSource.notifications.markRead("n-9"))).toBe("not_found");
  });
});

describe("notifications.markAllRead (THE-22 N-04)", () => {
  it("marks every notice read", async () => {
    fetchMock.mockImplementation(async () => empty());
    await expect(apiSource.notifications.markAllRead()).resolves.toBeUndefined();
    expect(await sent()).toEqual({ method: "POST", path: "/api/v1/me/notifications/read-all", auth: "Bearer token-1", body: null });
  });
});

describe("settings notification prefs (THE-22 N-09, FR-30)", () => {
  const prefs = { applications: true, terms: false, deliverables: true, payments: true, messages: false };

  it("reads the email switches", async () => {
    fetchMock.mockImplementation(async () => json(200, prefs));
    expect(await apiSource.settings.getNotificationPrefs()).toEqual(prefs);
    expect(await sent()).toEqual({ method: "GET", path: "/api/v1/me/notification-prefs", auth: "Bearer token-1", body: null });
  });

  it("saves the email switches and answers what is stored", async () => {
    fetchMock.mockImplementation(async () => json(200, prefs));
    expect(await apiSource.settings.setNotificationPrefs(prefs)).toEqual(prefs);
    expect(await sent()).toEqual({ method: "PUT", path: "/api/v1/me/notification-prefs", auth: "Bearer token-1", body: prefs });
  });
});
