import { api, authHeaders } from "@/lib/api/client";
import type { DataSource } from "../source";
import { unwrap } from "./errors";
import { toBrandCampaignList, toCampaign, toCampaignDetail, toCampaignPage, toCampaignRequest } from "./mappersCampaigns";

const one = (campaignId: string) => ({ params: { path: { id: campaignId } }, headers: authHeaders() });

/** The brand's side of campaigns (THE-14), and browsing for creators (THE-15). */
export const campaigns: Partial<DataSource["campaigns"]> = {
  async listMine(state) {
    return toBrandCampaignList(await unwrap(api.GET("/api/v1/me/campaigns", { params: { query: { state } }, headers: authHeaders() })));
  },
  async get(campaignId) {
    return toCampaignDetail(await unwrap(api.GET("/api/v1/campaigns/{id}", one(campaignId))));
  },
  async create(input) {
    return toCampaign(await unwrap(api.POST("/api/v1/me/campaigns", { body: toCampaignRequest(input), headers: authHeaders() })));
  },
  async update(campaignId, input) {
    return toCampaign(await unwrap(api.PUT("/api/v1/me/campaigns/{id}", { ...one(campaignId), body: toCampaignRequest(input) })));
  },
  async publish(campaignId) {
    return toCampaign(await unwrap(api.POST("/api/v1/me/campaigns/{id}/publish", one(campaignId))));
  },
  async close(campaignId) {
    return toCampaign(await unwrap(api.POST("/api/v1/me/campaigns/{id}/close", one(campaignId))));
  },
  async browse(query = {}) {
    const { nicheId: niche, ...rest } = query;
    return toCampaignPage(await unwrap(api.GET("/api/v1/campaigns", { params: { query: { ...rest, niche } }, headers: authHeaders() })));
  },
  async deleteDraft(campaignId) {
    await unwrap(api.DELETE("/api/v1/me/campaigns/{id}", one(campaignId)));
  },
};
