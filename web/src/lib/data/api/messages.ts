import { api, authHeaders } from "@/lib/api/client";
import type { DataSource } from "../source";
import { unwrap } from "./errors";
import { toMessage, toMessagePage } from "./mappersDeals";

/** A deal's message thread (THE-21). System lines come with the messages; the API writes them. */
export const messages: DataSource["messages"] = {
  async list(dealId, query = {}) {
    const asked = { before: query.before, limit: query.limit === undefined ? undefined : String(query.limit) };
    return toMessagePage(await unwrap(api.GET("/api/v1/deals/{id}/messages", { params: { path: { id: dealId }, query: asked }, headers: authHeaders() })));
  },
  async send(dealId, input) {
    const body = { body: input.body.trim(), attachmentFileIds: (input.attachments ?? []).map((file) => file.id) };
    return toMessage(await unwrap(api.POST("/api/v1/deals/{id}/messages", { params: { path: { id: dealId } }, headers: authHeaders(), body })));
  },
  async unreadTotal() {
    return (await unwrap(api.GET("/api/v1/me/unread-messages", { headers: authHeaders() }))).total ?? 0;
  },
};
