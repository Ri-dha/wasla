import { api, authHeaders } from "@/lib/api/client";
import type { components } from "@/lib/api/schema";
import type { DataSource } from "../source";
import type { AdminDealRow, AdminOverview, AuditRow } from "../types";
import { unwrap } from "./errors";
import { toAdminUserPage, toAdminUserRow } from "./mappers";
import { toCampaign } from "./mappersCampaigns";
import { toDealDetail, toDealSummary } from "./mappersDeals";

type Schemas = components["schemas"];

const userPath = (id: string) => ({ params: { path: { id } }, headers: authHeaders() });
const one = userPath;

const ROLES = ["admin", "brand", "creator"] as const;

function toOverview(view: Schemas["OverviewView"]): AdminOverview {
  const deals = view.dealsByState ?? {};
  return {
    users: { total: view.users?.total ?? 0, brands: view.users?.brands ?? 0, creators: view.users?.creators ?? 0 },
    campaigns: { open: view.campaigns?.open ?? 0, drafts: view.campaigns?.drafts ?? 0 },
    signedContracts: view.signedContracts ?? 0,
    pilotGate: view.pilotGate ?? 0,
    disputes: { open: view.disputes?.open ?? 0, oldestDays: view.disputes?.oldestDays ?? 0 },
    dealsByState: {
      negotiating: deals.negotiating ?? 0,
      active: deals.active ?? 0,
      in_review: deals.inReview ?? 0,
      completed: deals.completed ?? 0,
      cancelled: deals.cancelled ?? 0,
      disputed: deals.disputed ?? 0,
    },
    disputesWaiting: (view.disputesWaiting ?? []).map(toDealSummary),
    accountsToReview: (view.accountsToReview ?? []).map(toAdminUserRow),
  };
}

function toAdminDealRow(view: Schemas["AdminDealRowView"]): AdminDealRow {
  return { ...toDealSummary(view), disputeRaisedDaysAgo: view.disputeRaisedDaysAgo ?? null };
}

function toAuditRow(view: Schemas["AuditRowView"]): AuditRow {
  return {
    id: view.id ?? "",
    entityType: view.entityType ?? "",
    entityId: view.entityId ?? "",
    action: view.action ?? "",
    from: view.from ?? null,
    to: view.to ?? null,
    actorId: view.actorId ?? null,
    // The API names the system "system"; the page writes that in its own language.
    actorName: view.actorId ? (view.actorName ?? null) : null,
    actorRole: ROLES.find((role) => role === view.actorRole) ?? null,
    at: view.at ?? "",
  };
}

/** The admin's users (THE-37), and the overview, deals, disputes, campaign close and history (THE-23). */
export const admin: Partial<DataSource["admin"]> = {
  async overview() {
    return toOverview(await unwrap(api.GET("/api/v1/admin/overview", { headers: authHeaders() })));
  },
  async listUsers(query = {}) {
    const { text, role, status, page, pageSize } = query;
    return toAdminUserPage(await unwrap(api.GET("/api/v1/admin/users", { params: { query: { text, role, status, page, pageSize } }, headers: authHeaders() })));
  },
  async getUser(userId) {
    return toAdminUserRow(await unwrap(api.GET("/api/v1/admin/users/{id}", userPath(userId))));
  },
  async getDocument(userId) {
    return (await admin.getUser!(userId)).document;
  },
  async approveDocument(userId) {
    return toAdminUserRow(await unwrap(api.POST("/api/v1/admin/users/{id}/document/approve", userPath(userId))));
  },
  async rejectDocument(userId, note) {
    return toAdminUserRow(await unwrap(api.POST("/api/v1/admin/users/{id}/document/reject", { ...userPath(userId), body: { note } })));
  },
  async suspendUser(userId) {
    return toAdminUserRow(await unwrap(api.POST("/api/v1/admin/users/{id}/suspend", userPath(userId))));
  },
  async liftSuspension(userId) {
    return toAdminUserRow(await unwrap(api.POST("/api/v1/admin/users/{id}/lift-suspension", userPath(userId))));
  },
  async listDeals(query = {}) {
    const { state, disputesOnly, text } = query;
    const rows = await unwrap(api.GET("/api/v1/admin/deals", { params: { query: { state, disputesOnly: disputesOnly || undefined, text: text || undefined } }, headers: authHeaders() }));
    return rows.map(toAdminDealRow);
  },
  async getDeal(dealId) {
    const [view, versions] = await Promise.all([
      unwrap(api.GET("/api/v1/admin/deals/{id}", one(dealId))),
      unwrap(api.GET("/api/v1/deals/{id}/terms", one(dealId))),
    ]);
    return toDealDetail(view, versions);
  },
  async settleDispute(dealId, input) {
    const view = await unwrap(api.POST("/api/v1/admin/deals/{id}/settle", { ...one(dealId), body: { outcome: input.outcome, note: input.note } }));
    return toDealDetail(view, await unwrap(api.GET("/api/v1/deals/{id}/terms", one(dealId))));
  },
  async closeCampaign(campaignId, note) {
    return toCampaign(await unwrap(api.POST("/api/v1/admin/campaigns/{id}/close", { ...one(campaignId), body: { note } })));
  },
  async history(subject, id) {
    const rows = await unwrap(api.GET("/api/v1/admin/audit", { params: { query: { entityType: subject, entityId: id } }, headers: authHeaders() }));
    return rows.map(toAuditRow);
  },
};
