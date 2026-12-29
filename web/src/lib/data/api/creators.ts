import { api, authHeaders } from "@/lib/api/client";
import type { DataSource } from "../source";
import { unwrap } from "./errors";
import { toCreatorCard } from "./mappersCreator";

const one = (creatorId: string) => ({ params: { path: { creatorId } }, headers: authHeaders() });

/**
 * Creator search and the saved shortlist for brands (THE-17). Verified creators come first, then
 * the chosen sort; the platform, follower and engagement filters read connected accounts (THE-24).
 */
export const creators: DataSource["creators"] = {
  async search(query = {}) {
    const view = await unwrap(
      api.GET("/api/v1/creators", {
        params: {
          query: {
            text: query.text?.trim() || undefined,
            niche: query.nicheId || undefined,
            country: query.country || undefined,
            language: query.languageId || undefined,
            priceMax: query.priceMax,
            platform: query.platform || undefined,
            followersMin: query.followersMin,
            followersMax: query.followersMax,
            engagementMin: query.engagementMin,
            sort: query.sort,
            saved: query.savedOnly || undefined,
            page: query.page,
            pageSize: query.pageSize,
          },
        },
        headers: authHeaders(),
      }),
    );
    return {
      items: (view.items ?? []).map(toCreatorCard),
      total: view.total ?? 0,
      page: view.page ?? 1,
      pageSize: view.pageSize ?? 12,
      pageCount: view.pageCount ?? 1,
    };
  },
  async save(creatorId) {
    await unwrap(api.PUT("/api/v1/me/saved-creators/{creatorId}", one(creatorId)));
  },
  async unsave(creatorId) {
    await unwrap(api.DELETE("/api/v1/me/saved-creators/{creatorId}", one(creatorId)));
  },
  async listSaved() {
    return (await unwrap(api.GET("/api/v1/me/saved-creators", { headers: authHeaders() }))).map(toCreatorCard);
  },
};
