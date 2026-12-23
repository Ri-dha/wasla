import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { setAccessTokenSource } from "@/lib/api/client";
import { apiSource } from "../apiSource";

const screenshot = { id: "f-1", name: "shot.png", contentType: "image/png", size: 2048, url: "/api/v1/files/f-1" };
const view = {
  id: "dl-1",
  dealId: "d-1",
  title: "Unboxing reel",
  type: "reel",
  platform: "instagram",
  dueDate: "2027-01-10",
  state: "submitted",
  postUrl: "https://www.instagram.com/reel/C8abc/",
  screenshot,
  submittedAt: "2027-01-12T09:00:00Z",
  approvedAt: null,
  changeNote: null,
  daysLate: 2,
  can: { submit: true, approve: false, requestChanges: false },
};

const fetchMock = vi.fn<(request: Request) => Promise<Response>>();
const json = (status: number, body: unknown) => new Response(JSON.stringify(body), { status, headers: { "Content-Type": status < 400 ? "application/json" : "application/problem+json" } });

async function sent() {
  const [request] = fetchMock.mock.calls[0];
  const url = new URL(request.url);
  const text = await request.clone().text();
  return { method: request.method, path: url.pathname, auth: request.headers.get("Authorization"), body: text ? JSON.parse(text) : null };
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

describe("deliverables.submit (THE-19 DL-02, FR-20)", () => {
  it("posts the link and the screenshot's id, and reads the deliverable with its late days and what the viewer may do", async () => {
    fetchMock.mockImplementation(async () => json(200, view));
    const result = await apiSource.deliverables.submit("dl-1", { postUrl: view.postUrl, screenshot });
    expect(await sent()).toEqual({ method: "POST", path: "/api/v1/deliverables/dl-1/submit", auth: "Bearer token-1", body: { postUrl: view.postUrl, screenshotFileId: "f-1" } });
    expect(result).toEqual({ ...view, metrics: null });
  });

  it("sends no file id without a screenshot", async () => {
    fetchMock.mockImplementation(async () => json(200, { ...view, screenshot: null }));
    const result = await apiSource.deliverables.submit("dl-1", { postUrl: view.postUrl, screenshot: null });
    expect((await sent()).body).toEqual({ postUrl: view.postUrl });
    expect(result.screenshot).toBeNull();
  });

  it("reports a refused link on its field, a file that cannot be used, a deal that is not running and a deliverable that is not the caller's", async () => {
    fetchMock.mockImplementation(async () => json(400, { status: 400, code: "validation_failed", fields: { postUrl: "Enter the https link of the post on instagram" } }));
    await expect(apiSource.deliverables.submit("dl-1", { postUrl: "http://example.com" })).rejects.toMatchObject({ code: "validation", details: { field: "postUrl" } });
    fetchMock.mockImplementation(async () => json(400, { status: 400, code: "file_not_allowed" }));
    await expect(apiSource.deliverables.submit("dl-1", { postUrl: view.postUrl, screenshot })).rejects.toMatchObject({ code: "file_not_allowed" });
    fetchMock.mockImplementation(async () => json(409, { status: 409, code: "invalid_state" }));
    await expect(apiSource.deliverables.submit("dl-1", { postUrl: view.postUrl })).rejects.toMatchObject({ code: "invalid_state" });
    fetchMock.mockImplementation(async () => json(404, { status: 404, code: "deliverable_not_found" }));
    await expect(apiSource.deliverables.submit("dl-9", { postUrl: view.postUrl })).rejects.toMatchObject({ code: "deliverable_not_found" });
  });
});

describe("deliverables.approve (THE-19 DL-03, FR-21)", () => {
  it("posts with no body and reads the approved deliverable", async () => {
    fetchMock.mockImplementation(async () => json(200, { ...view, state: "approved", approvedAt: "2027-01-13T09:00:00Z", can: { submit: false, approve: false, requestChanges: false } }));
    const result = await apiSource.deliverables.approve("dl-1");
    expect(await sent()).toEqual({ method: "POST", path: "/api/v1/deliverables/dl-1/approve", auth: "Bearer token-1", body: null });
    expect(result.state).toBe("approved");
    expect(result.approvedAt).toBe("2027-01-13T09:00:00Z");
    expect(result).toMatchObject({ can: { submit: false, approve: false, requestChanges: false } });
  });

  it("reports a deliverable that is not waiting for review, and an admin's refusal", async () => {
    fetchMock.mockImplementation(async () => json(409, { status: 409, code: "invalid_state" }));
    await expect(apiSource.deliverables.approve("dl-1")).rejects.toMatchObject({ code: "invalid_state" });
    fetchMock.mockImplementation(async () => new Response(null, { status: 403 }));
    await expect(apiSource.deliverables.approve("dl-1")).rejects.toMatchObject({ code: "not_allowed" });
  });
});

describe("deliverables.requestChanges (THE-19 DL-03, FR-21)", () => {
  it("posts the note and reads the deliverable with it", async () => {
    fetchMock.mockImplementation(async () => json(200, { ...view, state: "changes_requested", changeNote: "Brighter light" }));
    const result = await apiSource.deliverables.requestChanges("dl-1", "Brighter light");
    expect(await sent()).toEqual({ method: "POST", path: "/api/v1/deliverables/dl-1/request-changes", auth: "Bearer token-1", body: { note: "Brighter light" } });
    expect(result.state).toBe("changes_requested");
    expect(result.changeNote).toBe("Brighter light");
  });

  it("reports used-up revisions and a missing note", async () => {
    fetchMock.mockImplementation(async () => json(409, { status: 409, code: "revisions_exhausted" }));
    await expect(apiSource.deliverables.requestChanges("dl-1", "Again")).rejects.toMatchObject({ code: "revisions_exhausted" });
    fetchMock.mockImplementation(async () => json(400, { status: 400, code: "validation_failed", fields: { note: "Write what should change" } }));
    await expect(apiSource.deliverables.requestChanges("dl-1", " ")).rejects.toMatchObject({ code: "validation", details: { field: "note" } });
  });
});
