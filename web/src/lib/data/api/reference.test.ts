import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { setAccessTokenSource } from "@/lib/api/client";
import type { DataSource } from "../source";

const view = {
  niches: [{ id: "food", label: { en: "Food", ar: "الطعام", ckb: "خواردن" } }],
  industries: [{ id: "retail", label: { en: "Retail", ar: "التجزئة", ckb: "تاکفرۆشی" } }],
  cities: [{ id: "erbil", label: { en: "Erbil", ar: "أربيل", ckb: "هەولێر" } }],
  languages: [{ id: "ckb", label: { en: "Kurdish", ar: "الكردية", ckb: "کوردی" } }],
  countries: [{ id: "IQ", label: { en: "Iraq", ar: "العراق", ckb: "عێراق" } }],
};

const fetchMock = vi.fn<(request: Request) => Promise<Response>>();
const json = (status: number, body: unknown) => new Response(JSON.stringify(body), { status, headers: { "Content-Type": "application/json" } });
let source: DataSource;

// A fresh module each time, so one test's cached lists do not answer the next.
beforeEach(async () => {
  vi.resetModules();
  vi.stubGlobal("fetch", fetchMock);
  setAccessTokenSource(() => "token-1");
  source = (await import("../apiSource")).apiSource;
});

afterEach(() => {
  fetchMock.mockReset();
  vi.unstubAllGlobals();
  setAccessTokenSource(null);
});

describe("reference (THE-13 P-01, FR-05)", () => {
  it("lists reads GET /api/v1/reference without a token and keeps the three-language labels", async () => {
    fetchMock.mockImplementation(async () => json(200, view));
    const lists = await source.reference.lists();
    const request = fetchMock.mock.calls[0][0];
    expect([request.method, new URL(request.url).pathname]).toEqual(["GET", "/api/v1/reference"]);
    expect(request.headers.has("Authorization")).toBe(false);
    expect(lists).toEqual(view);
  });

  it("lists is fetched once per session", async () => {
    fetchMock.mockImplementation(async () => json(200, view));
    const [first, second] = await Promise.all([source.reference.lists(), source.reference.lists()]);
    expect(await source.reference.lists()).toBe(first);
    expect(second).toBe(first);
    expect(fetchMock).toHaveBeenCalledTimes(1);
  });

  it("a failed read is not cached", async () => {
    fetchMock.mockImplementationOnce(async () => new Response(null, { status: 503 }));
    await expect(source.reference.lists()).rejects.toMatchObject({ code: "generic" });
    fetchMock.mockImplementation(async () => json(200, view));
    expect((await source.reference.lists()).cities[0].id).toBe("erbil");
    expect(fetchMock).toHaveBeenCalledTimes(2);
  });
});
