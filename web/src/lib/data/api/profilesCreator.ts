import { api, authHeaders } from "@/lib/api/client";
import { DataError, type DataSource } from "../source";
import { unwrap } from "./errors";
import { toCreatorProfileRequest, toCreatorProfileView, toRateCard, toRateCardRequest } from "./mappersCreator";

/** The pages ask for `not_found` when a profile is missing, hidden or switched off. */
async function orNotFound<T>(call: Promise<T>): Promise<T> {
  try {
    return await call;
  } catch (reason) {
    if (reason instanceof DataError && (reason.code as string) === "profile_not_found") throw new DataError("not_found");
    throw reason;
  }
}

export const creatorProfileMethods: Partial<DataSource["profiles"]> = {
  async getCreator(creatorId) {
    const call = creatorId
      ? api.GET("/api/v1/creators/{id}", { params: { path: { id: creatorId } }, headers: authHeaders() })
      : api.GET("/api/v1/me/creator-profile", { headers: authHeaders() });
    return toCreatorProfileView(await orNotFound(unwrap(call)));
  },
  async updateCreator(input) {
    return toCreatorProfileView(await unwrap(api.PUT("/api/v1/me/creator-profile", { body: toCreatorProfileRequest(input), headers: authHeaders() })));
  },
  // The public page: no token, so the answer is the same for everyone and a stale session cannot break it.
  async getPublicCreator(handle) {
    return toCreatorProfileView(await orNotFound(unwrap(api.GET("/api/v1/public/creators/{handle}", { params: { path: { handle } } }))));
  },
  async setPublicProfile(enabled) {
    return toCreatorProfileView(await unwrap(api.PUT("/api/v1/me/creator-profile/public-link", { body: { enabled }, headers: authHeaders() })));
  },
  async listRateCards() {
    return (await unwrap(api.GET("/api/v1/me/rate-cards", { headers: authHeaders() }))).map(toRateCard);
  },
  async addRateCard(input) {
    return toRateCard(await unwrap(api.POST("/api/v1/me/rate-cards", { body: toRateCardRequest(input), headers: authHeaders() })));
  },
  async updateRateCard(rateCardId, input) {
    return toRateCard(await unwrap(api.PUT("/api/v1/me/rate-cards/{id}", { params: { path: { id: rateCardId } }, body: toRateCardRequest(input), headers: authHeaders() })));
  },
  async removeRateCard(rateCardId) {
    await unwrap(api.DELETE("/api/v1/me/rate-cards/{id}", { params: { path: { id: rateCardId } }, headers: authHeaders() }));
  },
};
