import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { setAccessTokenSource } from "@/lib/api/client";
import { downloadFile, needsToken } from "./api/files";
import { apiSource } from "./apiSource";

const USER_ID = "7f1c0a52-0000-4000-8000-000000000001";
const fileView = { id: "f-1", name: "licence.pdf", contentType: "application/pdf", size: 1234, url: "/api/v1/files/f-1" };
const documentView = { id: "d-1", userId: USER_ID, kind: "TRADE_LICENCE", decision: "pending", note: null, uploadedAt: "2026-12-17T09:00:00Z", decidedAt: null, decidedByUserId: null, file: fileView };
const adminRow = {
  user: { id: USER_ID, email: "brand@example.com", displayName: "Noor", role: "BRAND", status: "active", reviewStatus: "pending", emailVerified: true, locale: "en", createdAt: "2026-12-16T08:00:00Z" },
  name: "Noor",
  image: null,
  document: documentView,
  hasConnectedAccount: null,
};

const fetchMock = vi.fn<(request: Request) => Promise<Response>>();
const json = (status: number, body: unknown) => new Response(JSON.stringify(body), { status, headers: { "Content-Type": status < 400 ? "application/json" : "application/problem+json" } });
const answerWith = (status: number, body: unknown) => fetchMock.mockImplementation(async () => json(status, body));

/** The one request the call under test sent. */
function sent() {
  expect(fetchMock).toHaveBeenCalledTimes(1);
  const request = fetchMock.mock.calls[0][0];
  const url = new URL(request.url);
  return { request, method: request.method, path: url.pathname, query: Object.fromEntries(url.searchParams) };
}

const codeOf = (promise: Promise<unknown>) => promise.then(() => "resolved", (reason: { code?: string }) => reason.code);

beforeEach(() => {
  vi.stubGlobal("fetch", fetchMock);
  setAccessTokenSource(() => "token-1");
});

afterEach(() => {
  fetchMock.mockReset();
  vi.unstubAllGlobals();
  setAccessTokenSource(null);
});

describe("apiSource structure", () => {
  it("answers not_implemented for a group or a method that is not wired yet", async () => {
    expect(await codeOf(apiSource.deals.raiseDispute("d-1", "Late"))).toBe("not_implemented");
    expect(await codeOf(apiSource.deliverables.approve("dl-1"))).toBe("not_implemented");
    expect(await codeOf(apiSource.payments.confirm("p-1"))).toBe("not_implemented");
    expect(await codeOf(apiSource.messages.list("d-1"))).toBe("not_implemented");
    expect(await codeOf(apiSource.admin.overview())).toBe("not_implemented");
    expect(await codeOf(apiSource.notifications.unreadCount())).toBe("not_implemented");
    expect(fetchMock).not.toHaveBeenCalled();
  });

  it("sends no Authorization header when signed out and reports the 401 as not_signed_in", async () => {
    setAccessTokenSource(null);
    fetchMock.mockImplementation(async () => new Response(null, { status: 401 }));
    expect(await codeOf(apiSource.files.upload(new Blob(["x"])))).toBe("not_signed_in");
    expect(sent().request.headers.has("Authorization")).toBe(false);
  });
});

describe("session", () => {
  it("currentUser reads /me and fills what the API does not send with empty defaults", async () => {
    answerWith(200, { id: USER_ID, email: "c@example.com", displayName: "Ali", role: "CREATOR", locale: "ar", emailVerified: false, reviewStatus: "rejected" });
    const user = await apiSource.session.currentUser();
    const { method, path, request } = sent();
    expect([method, path]).toEqual(["GET", "/api/v1/me"]);
    expect(request.headers.get("Authorization")).toBe("Bearer token-1");
    expect(user).toMatchObject({ id: USER_ID, role: "CREATOR", reviewStatus: "rejected", emailVerified: false, status: "active", brandId: null, creatorId: null, googleLinked: false, passwordChangedAt: "" });
  });

  it("currentUser is null when the session is gone", async () => {
    fetchMock.mockImplementation(async () => new Response(null, { status: 401 }));
    expect(await apiSource.session.currentUser()).toBeNull();
  });
});

describe("files", () => {
  it("upload posts the file and its purpose as multipart and maps the reference", async () => {
    answerWith(201, fileView);
    const stored = await apiSource.files.upload(new Blob(["%PDF-1.4"], { type: "application/pdf" }), "licence.pdf", "PAYMENT_RECEIPT");
    const { method, path, request } = sent();
    expect([method, path]).toEqual(["POST", "/api/v1/files"]);
    expect(request.headers.get("Authorization")).toBe("Bearer token-1");
    expect(request.headers.get("Content-Type")).toMatch(/^multipart\/form-data; boundary=/);
    const form = await request.formData();
    expect(form.get("purpose")).toBe("PAYMENT_RECEIPT");
    const part = form.get("file") as File;
    expect([part.name, part.type, await part.text()]).toEqual(["licence.pdf", "application/pdf", "%PDF-1.4"]);
    expect(stored).toEqual(fileView);
  });

  it("upload defaults the purpose and keeps a File's own name", async () => {
    answerWith(201, fileView);
    await apiSource.files.upload(new File(["x"], "note.png", { type: "image/png" }));
    const form = await sent().request.formData();
    expect(form.get("purpose")).toBe("MESSAGE_ATTACHMENT");
    expect((form.get("file") as File).name).toBe("note.png");
  });

  it("upload reports the API's refusals by code", async () => {
    answerWith(415, { code: "file_type_not_allowed" });
    expect(await codeOf(apiSource.files.upload(new Blob(["x"])))).toBe("file_type_not_allowed");
    answerWith(503, { code: "storage_unavailable" });
    expect(await codeOf(apiSource.files.upload(new Blob(["x"])))).toBe("storage_unavailable");
  });

  it("downloadFile fetches the bytes with the token; only API files need it", async () => {
    fetchMock.mockImplementation(async () => new Response("%PDF-1.4", { status: 200, headers: { "Content-Type": "application/pdf" } }));
    const bytes = await downloadFile(fileView);
    const { method, path, request } = sent();
    expect([method, path]).toEqual(["GET", "/api/v1/files/f-1"]);
    expect(request.headers.get("Authorization")).toBe("Bearer token-1");
    expect([bytes.type, await bytes.text()]).toEqual(["application/pdf", "%PDF-1.4"]);
    expect(needsToken(fileView)).toBe(true);
    expect(needsToken({ ...fileView, url: "/demo/documents/sample-id.pdf" })).toBe(false);
    expect(needsToken({ ...fileView, url: "blob:http://localhost/1" })).toBe(false);
  });

  it("downloadFile reports a file that is not the caller's as file_not_found", async () => {
    answerWith(404, { code: "file_not_found" });
    expect(await codeOf(downloadFile(fileView))).toBe("file_not_found");
  });
});

describe("profiles", () => {
  it("myDocument maps the document", async () => {
    answerWith(200, documentView);
    const document = await apiSource.profiles.myDocument();
    const { method, path, request } = sent();
    expect([method, path]).toEqual(["GET", "/api/v1/me/document"]);
    expect(request.headers.get("Authorization")).toBe("Bearer token-1");
    expect(document).toEqual({ ...documentView, file: fileView });
  });

  it("myDocument is null when the API answers 404 document_not_found", async () => {
    answerWith(404, { code: "document_not_found" });
    expect(await apiSource.profiles.myDocument()).toBeNull();
  });

  it("submitDocument puts the raw file as the `document` part", async () => {
    answerWith(200, { ...documentView, kind: "NATIONAL_ID" });
    const document = await apiSource.profiles.submitDocument(new Blob(["png"], { type: "image/png" }), "id.png");
    const { method, path, request } = sent();
    expect([method, path]).toEqual(["PUT", "/api/v1/me/document"]);
    expect(request.headers.get("Authorization")).toBe("Bearer token-1");
    const form = await request.formData();
    expect([...form.keys()]).toEqual(["document"]);
    const part = form.get("document") as File;
    expect([part.name, part.type, await part.text()]).toEqual(["id.png", "image/png", "png"]);
    expect(document).toMatchObject({ kind: "NATIONAL_ID", decision: "pending" });
  });

  it("submitDocument reports document_already_submitted", async () => {
    answerWith(409, { code: "document_already_submitted" });
    expect(await codeOf(apiSource.profiles.submitDocument(new Blob(["x"])))).toBe("document_already_submitted");
  });
});

describe("admin", () => {
  it("listUsers sends the filters and paging as query parameters and maps the page", async () => {
    answerWith(200, { items: [adminRow], page: 2, pageSize: 6, total: 7, pageCount: 2 });
    const page = await apiSource.admin.listUsers({ text: "noor", role: "BRAND", status: "needs_review", page: 2 });
    const { method, path, query, request } = sent();
    expect([method, path]).toEqual(["GET", "/api/v1/admin/users"]);
    expect(query).toEqual({ text: "noor", role: "BRAND", status: "needs_review", page: "2" });
    expect(request.headers.get("Authorization")).toBe("Bearer token-1");
    expect(page).toMatchObject({ page: 2, pageSize: 6, total: 7, pageCount: 2 });
    expect(page.items[0]).toMatchObject({ name: "Noor", image: null, hasConnectedAccount: null, user: { id: USER_ID, status: "active", createdAt: "2026-12-16T08:00:00Z", brandId: null }, document: { id: "d-1", file: fileView } });
  });

  it("listUsers sends no query when there are no filters", async () => {
    answerWith(200, { items: [], page: 1, pageSize: 6, total: 0, pageCount: 0 });
    expect((await apiSource.admin.listUsers()).items).toEqual([]);
    expect(sent().query).toEqual({});
  });

  it("getUser reads one row; getDocument takes the document from it", async () => {
    answerWith(200, adminRow);
    expect((await apiSource.admin.getUser(USER_ID)).user.email).toBe("brand@example.com");
    expect([sent().method, sent().path]).toEqual(["GET", `/api/v1/admin/users/${USER_ID}`]);
    fetchMock.mockClear();
    expect((await apiSource.admin.getDocument(USER_ID))?.id).toBe("d-1");
    expect(sent().path).toBe(`/api/v1/admin/users/${USER_ID}`);
    answerWith(200, { ...adminRow, document: null });
    expect(await apiSource.admin.getDocument(USER_ID)).toBeNull();
  });

  it("getUser reports user_not_found", async () => {
    answerWith(404, { code: "user_not_found" });
    expect(await codeOf(apiSource.admin.getUser(USER_ID))).toBe("user_not_found");
  });

  it("approveDocument posts by user id and returns the whole row", async () => {
    answerWith(200, { ...adminRow, user: { ...adminRow.user, reviewStatus: "approved" }, document: { ...documentView, decision: "approved" } });
    const row = await apiSource.admin.approveDocument(USER_ID);
    const { method, path, request } = sent();
    expect([method, path]).toEqual(["POST", `/api/v1/admin/users/${USER_ID}/document/approve`]);
    expect(request.headers.get("Authorization")).toBe("Bearer token-1");
    expect([row.user.reviewStatus, row.document?.decision]).toEqual(["approved", "approved"]);
  });

  it("rejectDocument posts the note as JSON", async () => {
    answerWith(200, { ...adminRow, document: { ...documentView, decision: "rejected", note: "Blurry" } });
    const row = await apiSource.admin.rejectDocument(USER_ID, "Blurry");
    const { method, path, request } = sent();
    expect([method, path]).toEqual(["POST", `/api/v1/admin/users/${USER_ID}/document/reject`]);
    expect(request.headers.get("Content-Type")).toBe("application/json");
    expect(await request.json()).toEqual({ note: "Blurry" });
    expect(row.document).toMatchObject({ decision: "rejected", note: "Blurry" });
  });

  it("rejectDocument reports note_required and note_too_long", async () => {
    answerWith(400, { code: "note_required" });
    expect(await codeOf(apiSource.admin.rejectDocument(USER_ID, " "))).toBe("note_required");
    answerWith(400, { code: "note_too_long" });
    expect(await codeOf(apiSource.admin.rejectDocument(USER_ID, "x".repeat(1001)))).toBe("note_too_long");
  });

  it("suspendUser and liftSuspension post by user id and return the row", async () => {
    answerWith(200, { ...adminRow, user: { ...adminRow.user, status: "suspended" } });
    expect((await apiSource.admin.suspendUser(USER_ID)).user.status).toBe("suspended");
    expect([sent().method, sent().path]).toEqual(["POST", `/api/v1/admin/users/${USER_ID}/suspend`]);
    fetchMock.mockClear();
    answerWith(200, adminRow);
    expect((await apiSource.admin.liftSuspension(USER_ID)).user.status).toBe("active");
    expect([sent().method, sent().path]).toEqual(["POST", `/api/v1/admin/users/${USER_ID}/lift-suspension`]);
  });

  it("suspendUser reports not_allowed for the admin's own account or another admin", async () => {
    answerWith(403, { code: "not_allowed" });
    expect(await codeOf(apiSource.admin.suspendUser(USER_ID))).toBe("not_allowed");
  });
});
