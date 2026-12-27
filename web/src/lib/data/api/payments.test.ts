import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { setAccessTokenSource } from "@/lib/api/client";
import { apiSource } from "../apiSource";

const receipt = { id: "f-1", name: "receipt.pdf", contentType: "application/pdf", size: 4096, url: "/api/v1/files/f-1" };
const view = {
  id: "p-1",
  dealId: "d-1",
  sequence: 1,
  amount: 125000,
  currency: "IQD",
  dueDate: "2027-01-10",
  state: "marked_paid",
  trigger: "on_start",
  reference: "ZC-88",
  receipt,
  markedPaidAt: "2027-01-08T09:00:00Z",
  confirmedAt: null,
  notReceivedNote: null,
  autoConfirmsOn: "2027-01-22",
  can: { markPaid: false, unmark: true, confirm: false, reportNotReceived: false },
};
const pending = { ...view, state: "pending", reference: null, receipt: null, markedPaidAt: null, autoConfirmsOn: null, can: { ...view.can, markPaid: true, unmark: false } };
const totals = { agreed: 250000, owed: 125000, owedCount: 1, markedPaid: 125000, markedPaidCount: 1, confirmed: 0, confirmedCount: 0, overdue: 125000, overdueCount: 1, overdueMaxDays: 2, outstanding: 250000, outstandingCount: 2 };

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

describe("payments.markPaid (THE-20 PY-02, FR-26)", () => {
  it("posts the trimmed reference and the receipt's id, and reads the payment with its auto-confirm day and what the viewer may do", async () => {
    fetchMock.mockImplementation(async () => json(200, view));
    const result = await apiSource.payments.markPaid("p-1", { reference: " ZC-88 ", receipt });
    expect(await sent()).toEqual({ method: "POST", path: "/api/v1/payments/p-1/mark-paid", auth: "Bearer token-1", body: { reference: "ZC-88", receiptFileId: "f-1" } });
    expect(result).toEqual({ ...view, closedByAdminAt: null });
  });

  it("sends neither without a reference and a receipt", async () => {
    fetchMock.mockImplementation(async () => json(200, { ...view, reference: null, receipt: null }));
    const result = await apiSource.payments.markPaid("p-1");
    expect((await sent()).body).toEqual({});
    expect(result).toMatchObject({ reference: null, receipt: null });
  });

  it("reports a reference that is too long, a file that cannot be used, a payment that is not pending and one that is not the caller's", async () => {
    fetchMock.mockImplementation(async () => json(400, { status: 400, code: "validation_failed", fields: { reference: "Keep the reference to 120 characters" } }));
    await expect(apiSource.payments.markPaid("p-1", { reference: "x".repeat(121) })).rejects.toMatchObject({ code: "validation", details: { field: "reference" } });
    fetchMock.mockImplementation(async () => json(400, { status: 400, code: "file_not_allowed" }));
    await expect(apiSource.payments.markPaid("p-1", { receipt })).rejects.toMatchObject({ code: "file_not_allowed" });
    fetchMock.mockImplementation(async () => json(409, { status: 409, code: "invalid_state" }));
    await expect(apiSource.payments.markPaid("p-1")).rejects.toMatchObject({ code: "invalid_state" });
    fetchMock.mockImplementation(async () => json(404, { status: 404, code: "payment_not_found" }));
    await expect(apiSource.payments.markPaid("p-9")).rejects.toMatchObject({ code: "payment_not_found" });
  });
});

describe("payments.unmark (THE-20, FR-26)", () => {
  it("posts with no body and reads the payment pending again, with nothing left of the marking", async () => {
    fetchMock.mockImplementation(async () => json(200, pending));
    const result = await apiSource.payments.unmark("p-1");
    expect(await sent()).toEqual({ method: "POST", path: "/api/v1/payments/p-1/unmark", auth: "Bearer token-1", body: null });
    expect(result).toMatchObject({ state: "pending", reference: null, receipt: null, markedPaidAt: null, autoConfirmsOn: null, can: { markPaid: true, unmark: false } });
  });

  it("reports a payment the creator has confirmed already, and the creator's refusal", async () => {
    fetchMock.mockImplementation(async () => json(409, { status: 409, code: "invalid_state" }));
    await expect(apiSource.payments.unmark("p-1")).rejects.toMatchObject({ code: "invalid_state" });
    fetchMock.mockImplementation(async () => new Response(null, { status: 403 }));
    await expect(apiSource.payments.unmark("p-1")).rejects.toMatchObject({ code: "not_allowed" });
  });
});

describe("payments.confirm (THE-20 PY-02, FR-26)", () => {
  it("posts with no body and reads the confirmed payment", async () => {
    fetchMock.mockImplementation(async () => json(200, { ...view, state: "confirmed", confirmedAt: "2027-01-09T09:00:00Z", autoConfirmsOn: null, can: { ...view.can, unmark: false } }));
    const result = await apiSource.payments.confirm("p-1");
    expect(await sent()).toEqual({ method: "POST", path: "/api/v1/payments/p-1/confirm", auth: "Bearer token-1", body: null });
    expect(result).toMatchObject({ state: "confirmed", confirmedAt: "2027-01-09T09:00:00Z", autoConfirmsOn: null });
    expect(result.can).toEqual({ markPaid: false, unmark: false, confirm: false, reportNotReceived: false });
  });

  it("reports a payment that is not marked paid, and the brand's or an admin's refusal", async () => {
    fetchMock.mockImplementation(async () => json(409, { status: 409, code: "invalid_state" }));
    await expect(apiSource.payments.confirm("p-1")).rejects.toMatchObject({ code: "invalid_state" });
    fetchMock.mockImplementation(async () => json(403, { status: 403, code: "not_allowed" }));
    await expect(apiSource.payments.confirm("p-1")).rejects.toMatchObject({ code: "not_allowed" });
  });
});

describe("payments.reportNotReceived (THE-20, FR-26)", () => {
  it("posts the note and reads the payment pending again with it", async () => {
    fetchMock.mockImplementation(async () => json(200, { ...pending, notReceivedNote: "Nothing arrived", can: { ...view.can, unmark: false } }));
    const result = await apiSource.payments.reportNotReceived("p-1", "Nothing arrived");
    expect(await sent()).toEqual({ method: "POST", path: "/api/v1/payments/p-1/not-received", auth: "Bearer token-1", body: { note: "Nothing arrived" } });
    expect(result).toMatchObject({ state: "pending", notReceivedNote: "Nothing arrived", reference: null });
  });

  it("reports a missing note on its field", async () => {
    fetchMock.mockImplementation(async () => json(400, { status: 400, code: "validation_failed", fields: { note: "Write what is missing" } }));
    await expect(apiSource.payments.reportNotReceived("p-1", " ")).rejects.toMatchObject({ code: "validation", details: { field: "note" } });
  });
});

describe("payments.list (THE-20 PY-04, FR-27)", () => {
  const brand = { id: "b-1", userId: "u-1", name: "Zain Cafe", logo: null, cityId: "baghdad", industryId: "food", website: "" };
  const creator = { id: "c-1", userId: "u-2", displayName: "Ali Eats", photo: null, cityId: "basra", nicheIds: ["food"], verified: false };
  const row = { payment: { ...pending, state: "overdue" }, of: 2, deal: { id: "d-1", state: "active" }, campaign: { id: "k-1", title: "Eid sweets box" }, brand, creator, daysOverdue: 2 };

  it("asks for one state and reads the rows with their deal, campaign and both parties, and the totals", async () => {
    fetchMock.mockImplementation(async () => json(200, { rows: [row], totals }));
    const result = await apiSource.payments.list("overdue");
    expect(await sent()).toMatchObject({ method: "GET", path: "/api/v1/me/payments?state=overdue", auth: "Bearer token-1" });
    expect(result.totals).toEqual(totals);
    expect(result.rows).toHaveLength(1);
    expect(result.rows[0]).toMatchObject({ of: 2, daysOverdue: 2, deal: { id: "d-1", state: "active" }, campaign: { id: "k-1", title: "Eid sweets box" } });
    expect(result.rows[0].payment).toMatchObject({ id: "p-1", state: "overdue", can: { markPaid: true } });
    expect(result.rows[0].brand.name).toBe("Zain Cafe");
    expect(result.rows[0].creator.displayName).toBe("Ali Eats");
  });

  it("asks for every state without one", async () => {
    fetchMock.mockImplementation(async () => json(200, { rows: [], totals: {} }));
    const result = await apiSource.payments.list();
    expect((await sent()).path).toBe("/api/v1/me/payments");
    expect(result).toMatchObject({ rows: [], totals: { agreed: 0, outstandingCount: 0 } });
  });
});

describe("payments.exportCsv (THE-20 PY-07)", () => {
  const file = (headers: Record<string, string>) => new Response("\uFEFFcampaign,brand\r\n", { status: 200, headers: { "Content-Type": "text/csv;charset=UTF-8", ...headers } });

  it("fetches the file with the access token and the state, and names it as the API does", async () => {
    fetchMock.mockImplementation(async () => file({ "Content-Disposition": 'attachment; filename="wasla-payments-2027-01-12.csv"' }));
    const result = await apiSource.payments.exportCsv("confirmed");
    expect(await sent()).toMatchObject({ method: "GET", path: "/api/v1/me/payments.csv?state=confirmed", auth: "Bearer token-1" });
    expect(result.name).toBe("wasla-payments-2027-01-12.csv");
    expect(new Uint8Array(await result.blob.arrayBuffer()).slice(0, 3)).toEqual(new Uint8Array([0xef, 0xbb, 0xbf]));
  });

  it("names the file itself when the answer does not, and reports a refusal", async () => {
    fetchMock.mockImplementation(async () => file({}));
    expect((await apiSource.payments.exportCsv()).name).toMatch(/^wasla-payments-\d{4}-\d{2}-\d{2}\.csv$/);
    fetchMock.mockImplementation(async () => new Response(null, { status: 401 }));
    await expect(apiSource.payments.exportCsv()).rejects.toMatchObject({ code: "not_signed_in" });
  });
});
