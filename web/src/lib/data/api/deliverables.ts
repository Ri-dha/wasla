import { api, authHeaders } from "@/lib/api/client";
import type { DataSource } from "../source";
import { unwrap } from "./errors";
import { toDeliverable } from "./mappersDeals";

const one = (deliverableId: string) => ({ params: { path: { id: deliverableId } }, headers: authHeaders() });

/** Submitting and reviewing deliverables (THE-19). Each answer is the deliverable as the caller now sees it. */
export const deliverables: DataSource["deliverables"] = {
  async submit(deliverableId, input) {
    const body = { postUrl: input.postUrl, screenshotFileId: input.screenshot?.id };
    return toDeliverable(await unwrap(api.POST("/api/v1/deliverables/{id}/submit", { ...one(deliverableId), body })));
  },
  async approve(deliverableId) {
    return toDeliverable(await unwrap(api.POST("/api/v1/deliverables/{id}/approve", one(deliverableId))));
  },
  async requestChanges(deliverableId, note) {
    return toDeliverable(await unwrap(api.POST("/api/v1/deliverables/{id}/request-changes", { ...one(deliverableId), body: { note } })));
  },
};
