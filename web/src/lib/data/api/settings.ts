import { api, authHeaders } from "@/lib/api/client";
import type { DataSource } from "../source";
import type { FileRef } from "../types";
import { unwrap } from "./errors";
import { toUser } from "./mappers";
import { notificationSettings } from "./notifications";

export const EXPORT_FILE_NAME = "wasla-my-data.json";

/** Settings (THE-38 N-08, N-10, N-11): language, password, email, the data export and deleting the account. */
export const settings: DataSource["settings"] = {
  ...notificationSettings,
  async setLanguage(locale) {
    return toUser(await unwrap(api.PUT("/api/v1/me/locale", { headers: authHeaders(), body: { locale } })));
  },
  async changeEmail({ email, password }) {
    return toUser(await unwrap(api.POST("/api/v1/me/email", { headers: authHeaders(), body: { email: email.trim(), password } })));
  },
  async confirmEmailChange(token) {
    return toUser(await unwrap(api.POST("/api/v1/auth/confirm-email-change", { body: { token } })));
  },
  async changePassword({ current, next }) {
    // The answer also sets a new refresh cookie: this session goes on, every other one is signed out.
    await unwrap(api.POST("/api/v1/me/password", { headers: authHeaders(), body: { currentPassword: current, newPassword: next } }));
  },
  async exportMyData(): Promise<FileRef> {
    const bytes = (await unwrap(api.GET("/api/v1/me/export", { headers: authHeaders(), parseAs: "blob" }))) as unknown as Blob;
    const file = new Blob([bytes], { type: "application/json" });
    return { id: "export", name: EXPORT_FILE_NAME, contentType: "application/json", size: file.size, url: URL.createObjectURL(file) };
  },
  async deletePreview() {
    const preview = await unwrap(api.GET("/api/v1/me/delete-preview", { headers: authHeaders() }));
    return {
      activeDeals: preview.activeDeals ?? 0,
      openCampaigns: preview.openCampaigns ?? 0,
      draftCampaigns: preview.draftCampaigns ?? 0,
      applicantsToReject: preview.applicantsToReject ?? 0,
      invitationsToWithdraw: preview.invitationsToWithdraw ?? 0,
      applicationsToWithdraw: preview.applicationsToWithdraw ?? 0,
      invitationsToDecline: preview.invitationsToDecline ?? 0,
    };
  },
  async deleteAccount(password) {
    await unwrap(api.POST("/api/v1/me/delete", { headers: authHeaders(), body: { password } }));
  },
};
