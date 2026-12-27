import { api, authHeaders } from "@/lib/api/client";
import type { components } from "@/lib/api/schema";
import type { DataSource } from "../source";
import type { DealDetail } from "../types";
import { unwrap } from "./errors";
import { toDealDetail, toDealList, toTerms, toTermsRequest } from "./mappersDeals";

const one = (dealId: string) => ({ params: { path: { id: dealId } }, headers: authHeaders() });

const versionsOf = (dealId: string) => unwrap(api.GET("/api/v1/deals/{id}/terms", one(dealId)));

/** The answer to an action is the deal; the page also lists every version. */
async function withVersions(dealId: string, view: components["schemas"]["DealDetailView"]): Promise<DealDetail> {
  return toDealDetail(view, await versionsOf(dealId));
}

/**
 * Deals and their terms (THE-18), and raising a dispute or taking it back (THE-23). Deliverables
 * come with the deal and move through `deliverables.ts` (THE-19) and payments through
 * `payments.ts` (THE-20).
 */
export const deals: Partial<DataSource["deals"]> = {
  async list(tab) {
    return toDealList(await unwrap(api.GET("/api/v1/me/deals", { params: { query: { tab } }, headers: authHeaders() })));
  },
  async get(dealId) {
    const [view, versions] = await Promise.all([unwrap(api.GET("/api/v1/deals/{id}", one(dealId))), versionsOf(dealId)]);
    return toDealDetail(view, versions);
  },
  async listTermsVersions(dealId) {
    return (await versionsOf(dealId)).map(toTerms);
  },
  async editTerms(dealId, input) {
    return toTerms(await unwrap(api.POST("/api/v1/deals/{id}/terms", { ...one(dealId), body: toTermsRequest(input) })));
  },
  async acceptTerms(dealId, version) {
    const view = await unwrap(
      api.POST("/api/v1/deals/{id}/terms/{version}/accept", { params: { path: { id: dealId, version: String(version) } }, headers: authHeaders() }),
    );
    return withVersions(dealId, view);
  },
  async cancel(dealId) {
    return withVersions(dealId, await unwrap(api.POST("/api/v1/deals/{id}/cancel", one(dealId))));
  },
  async raiseDispute(dealId, reason) {
    return withVersions(dealId, await unwrap(api.POST("/api/v1/deals/{id}/dispute", { ...one(dealId), body: { reason } })));
  },
  async withdrawDispute(dealId) {
    return withVersions(dealId, await unwrap(api.POST("/api/v1/deals/{id}/dispute/withdraw", one(dealId))));
  },
};
