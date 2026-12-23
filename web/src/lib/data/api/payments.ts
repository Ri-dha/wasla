import { api, authHeaders } from "@/lib/api/client";
import { baghdadToday } from "@/lib/format";
import type { DataSource } from "../source";
import { unwrap } from "./errors";
import { toPayment, toPaymentList } from "./mappersDeals";

const one = (paymentId: string) => ({ params: { path: { id: paymentId } }, headers: authHeaders() });

/** Payment status tracking (THE-20). Each move answers the payment as the caller now sees it. */
export const payments: DataSource["payments"] = {
  async list(state) {
    return toPaymentList(await unwrap(api.GET("/api/v1/me/payments", { params: { query: { state } }, headers: authHeaders() })));
  },
  async markPaid(paymentId, input = {}) {
    const body = { reference: input.reference?.trim() || undefined, receiptFileId: input.receipt?.id };
    return toPayment(await unwrap(api.POST("/api/v1/payments/{id}/mark-paid", { ...one(paymentId), body })));
  },
  async unmark(paymentId) {
    return toPayment(await unwrap(api.POST("/api/v1/payments/{id}/unmark", one(paymentId))));
  },
  async confirm(paymentId) {
    return toPayment(await unwrap(api.POST("/api/v1/payments/{id}/confirm", one(paymentId))));
  },
  async reportNotReceived(paymentId, note) {
    return toPayment(await unwrap(api.POST("/api/v1/payments/{id}/not-received", { ...one(paymentId), body: { note } })));
  },
  async exportCsv(state) {
    const call = api.GET("/api/v1/me/payments.csv", { params: { query: { state } }, headers: authHeaders(), parseAs: "blob" });
    const blob = (await unwrap(call)) as unknown as Blob;
    const named = /filename="([^"]+)"/.exec((await call).response.headers.get("Content-Disposition") ?? "");
    return { name: named?.[1] ?? `wasla-payments-${baghdadToday()}.csv`, blob };
  },
};
