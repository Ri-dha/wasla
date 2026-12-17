import { api, authHeaders } from "@/lib/api/client";
import type { DataSource } from "../source";
import { unwrap } from "./errors";
import { toBrandProfile, toBrandProfileRequest } from "./mappersBrand";

export const brandProfileMethods: Partial<DataSource["profiles"]> = {
  async getBrand(brandId) {
    const headers = authHeaders();
    const call = brandId ? api.GET("/api/v1/brands/{id}", { params: { path: { id: brandId } }, headers }) : api.GET("/api/v1/me/brand-profile", { headers });
    return toBrandProfile(await unwrap(call));
  },
  async updateBrand(input) {
    return toBrandProfile(await unwrap(api.PUT("/api/v1/me/brand-profile", { body: toBrandProfileRequest(input), headers: authHeaders() })));
  },
};
