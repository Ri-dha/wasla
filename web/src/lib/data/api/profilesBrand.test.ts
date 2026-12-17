import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { setAccessTokenSource } from "@/lib/api/client";
import { apiSource } from "../apiSource";
import type { BrandProfileInput } from "../types";

const logoView = { id: "f-9", name: "logo.png", contentType: "image/png", size: 2048, url: "/api/v1/public/files/f-9" };
const view = {
  id: "b-1",
  userId: "u-1",
  name: "Zain Cafe",
  contactName: "",
  logo: logoView,
  website: "https://zain.example",
  industryId: "food_drink",
  country: "IQ",
  cityId: "erbil",
  description: "Coffee in Erbil.",
  createdAt: "2026-12-17T09:00:00Z",
};
const input: BrandProfileInput = { name: "Zain Cafe", logo: logoView, website: "https://zain.example", industryId: "food_drink", country: "IQ", cityId: "erbil", description: "Coffee in Erbil." };

const fetchMock = vi.fn<(request: Request) => Promise<Response>>();
const json = (status: number, body: unknown) => new Response(JSON.stringify(body), { status, headers: { "Content-Type": status < 400 ? "application/json" : "application/problem+json" } });

/** The one request the call under test sent; the body is read before the call resolves. */
async function sent() {
  expect(fetchMock).toHaveBeenCalledTimes(1);
  const request = fetchMock.mock.calls[0][0];
  return { method: request.method, path: new URL(request.url).pathname, auth: request.headers.get("Authorization"), body: request.method === "GET" ? null : await request.clone().json() };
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

describe("profiles.getBrand (THE-13 P-04, PRD A4)", () => {
  it("reads the signed-in brand's own profile and maps the logo", async () => {
    fetchMock.mockImplementation(async () => json(200, view));
    const brand = await apiSource.profiles.getBrand();
    expect(await sent()).toEqual({ method: "GET", path: "/api/v1/me/brand-profile", auth: "Bearer token-1", body: null });
    expect(brand).toEqual(view);
  });

  it("reads another brand by id and fills a new profile's gaps with empty values", async () => {
    fetchMock.mockImplementation(async () => json(200, { id: "b-2", userId: "u-2", name: "Noor", country: "IQ", logo: null, createdAt: "2026-12-17T09:00:00Z" }));
    const brand = await apiSource.profiles.getBrand("b-2");
    expect((await sent()).path).toBe("/api/v1/brands/b-2");
    expect(brand).toEqual({ id: "b-2", userId: "u-2", name: "Noor", contactName: "", logo: null, website: "", industryId: "", country: "IQ", cityId: "", description: "", createdAt: "2026-12-17T09:00:00Z" });
  });

  it("reports a creator's or an unknown id's 404 as profile_not_found", async () => {
    fetchMock.mockImplementation(async () => json(404, { status: 404, code: "profile_not_found" }));
    await expect(apiSource.profiles.getBrand()).rejects.toMatchObject({ name: "DataError", code: "profile_not_found" });
  });
});

describe("profiles.updateBrand (THE-13 P-04, PRD A4)", () => {
  it("sends the logo as its file id and returns the saved profile", async () => {
    fetchMock.mockImplementation(async () => json(200, view));
    const brand = await apiSource.profiles.updateBrand(input);
    expect(await sent()).toEqual({
      method: "PUT",
      path: "/api/v1/me/brand-profile",
      auth: "Bearer token-1",
      body: { name: "Zain Cafe", logoFileId: "f-9", website: "https://zain.example", industryId: "food_drink", country: "IQ", cityId: "erbil", description: "Coffee in Erbil." },
    });
    expect(brand.logo).toEqual(logoView);
  });

  it("leaves the logo out when it was removed", async () => {
    fetchMock.mockImplementation(async () => json(200, { ...view, logo: null }));
    const brand = await apiSource.profiles.updateBrand({ ...input, logo: null });
    expect((await sent()).body).not.toHaveProperty("logoFileId");
    expect(brand.logo).toBeNull();
  });

  it("names the refused field of a validation problem", async () => {
    fetchMock.mockImplementation(async () => json(400, { status: 400, code: "validation_failed", fields: { website: "Enter a web address" } }));
    await expect(apiSource.profiles.updateBrand(input)).rejects.toMatchObject({ code: "validation", details: { field: "website" } });
  });

  it("passes file_not_allowed through for a logo that is not the caller's", async () => {
    fetchMock.mockImplementation(async () => json(400, { status: 400, code: "file_not_allowed" }));
    await expect(apiSource.profiles.updateBrand(input)).rejects.toMatchObject({ code: "file_not_allowed" });
  });
});
