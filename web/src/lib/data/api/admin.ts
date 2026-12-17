import { api, authHeaders } from "@/lib/api/client";
import type { DataSource } from "../source";
import { unwrap } from "./errors";
import { toAdminUserPage, toAdminUserRow } from "./mappers";

const userPath = (id: string) => ({ params: { path: { id } }, headers: authHeaders() });

export const admin: Partial<DataSource["admin"]> = {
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
};
