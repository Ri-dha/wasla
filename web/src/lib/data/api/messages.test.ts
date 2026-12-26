import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { setAccessTokenSource } from "@/lib/api/client";
import { apiSource } from "../apiSource";

const shot = { id: "f-1", name: "shot.png", contentType: "image/png", size: 2048, url: "/api/v1/files/f-1" };
const hello = {
  id: "m-2",
  dealId: "d-1",
  kind: "user",
  authorUserId: "u-2",
  authorParty: "creator",
  authorName: "Ali Eats",
  body: "Here is the shot",
  attachments: [shot],
  createdAt: "2027-01-08T09:00:00Z",
  system: null,
};
const opening = {
  id: "m-1",
  dealId: "d-1",
  kind: "system",
  authorUserId: null,
  authorParty: "creator",
  authorName: "Ali Eats",
  body: "",
  attachments: [],
  createdAt: "2027-01-07T09:00:00Z",
  system: { event: "deal_created", params: { source: "application", actor: "Ali Eats", amount: 250000, pitch: "I film food every week." } },
};
const completed = { ...opening, id: "m-3", authorParty: null, authorName: "", system: { event: "deal_completed", params: {} } };

const fetchMock = vi.fn<(request: Request) => Promise<Response>>();
const json = (status: number, body: unknown) => new Response(JSON.stringify(body), { status, headers: { "Content-Type": status < 400 ? "application/json" : "application/problem+json" } });

async function sent() {
  const [request] = fetchMock.mock.calls[0];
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

describe("messages.list (THE-21 M-02, M-03, FR-23)", () => {
  it("reads the newest page, oldest first, with system lines and their facts", async () => {
    fetchMock.mockImplementation(async () => json(200, { messages: [opening, hello, completed], hasMore: true }));
    const page = await apiSource.messages.list("d-1");
    expect(await sent()).toEqual({ method: "GET", path: "/api/v1/deals/d-1/messages", auth: "Bearer token-1", body: null });
    expect(page.hasMore).toBe(true);
    expect(page.messages).toEqual([opening, hello, { ...completed, system: { event: "deal_completed", params: {} } }]);
    expect(page.messages[1].attachments).toEqual([shot]);
  });

  it("asks for the page before a message, of the size given", async () => {
    fetchMock.mockImplementation(async () => json(200, { messages: [], hasMore: false }));
    expect(await apiSource.messages.list("d-1", { before: "m-2", limit: 20 })).toEqual({ messages: [], hasMore: false });
    expect((await sent()).path).toBe("/api/v1/deals/d-1/messages?before=m-2&limit=20");
  });

  it("reports a thread the viewer may not read (FR-03)", async () => {
    fetchMock.mockImplementation(async () => json(404, { code: "deal_not_found" }));
    await expect(apiSource.messages.list("d-9")).rejects.toMatchObject({ code: "deal_not_found" });
  });
});

describe("messages.send (THE-21 M-02, FR-23, NFR-05)", () => {
  it("posts the trimmed text and the ids of the attachments, and reads the message", async () => {
    fetchMock.mockImplementation(async () => json(201, hello));
    const message = await apiSource.messages.send("d-1", { body: "  Here is the shot ", attachments: [shot] });
    expect(await sent()).toEqual({ method: "POST", path: "/api/v1/deals/d-1/messages", auth: "Bearer token-1", body: { body: "Here is the shot", attachmentFileIds: ["f-1"] } });
    expect(message).toEqual(hello);
  });

  it("sends text alone with no attachment ids", async () => {
    fetchMock.mockImplementation(async () => json(201, { ...hello, attachments: [] }));
    await apiSource.messages.send("d-1", { body: "Hello" });
    expect((await sent()).body).toEqual({ body: "Hello", attachmentFileIds: [] });
  });

  it("reports a thread that has ended, a refused file, an empty message and the rate limit", async () => {
    for (const [status, code] of [[409, "invalid_state"], [400, "file_not_allowed"], [400, "validation_failed"], [429, "rate_limited"]] as const) {
      fetchMock.mockImplementation(async () => json(status, { code }));
      await expect(apiSource.messages.send("d-1", { body: "Hello" })).rejects.toMatchObject({ code: code === "validation_failed" ? "validation" : code });
    }
  });
});

describe("messages.unreadTotal (THE-21, FR-23)", () => {
  it("reads the total across the viewer's deals", async () => {
    fetchMock.mockImplementation(async () => json(200, { total: 4 }));
    expect(await apiSource.messages.unreadTotal()).toBe(4);
    expect(await sent()).toEqual({ method: "GET", path: "/api/v1/me/unread-messages", auth: "Bearer token-1", body: null });
  });

  it("is 0 when the API sends nothing", async () => {
    fetchMock.mockImplementation(async () => json(200, {}));
    expect(await apiSource.messages.unreadTotal()).toBe(0);
  });
});
