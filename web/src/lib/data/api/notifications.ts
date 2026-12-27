import { api, authHeaders } from "@/lib/api/client";
import type { components } from "@/lib/api/schema";
import type { DataSource } from "../source";
import type { Notification, NotificationKind, NotificationPrefs, Page } from "../types";
import { unwrap } from "./errors";

type Schemas = components["schemas"];

const dealTabs = ["terms", "work", "messages"] as const;

function toTarget(target: Schemas["TargetView"] | undefined): Notification["target"] {
  const id = target?.id ?? "";
  switch (target?.type) {
    case "deal":
      return { type: "deal", id, tab: dealTabs.find((tab) => tab === target.tab) ?? "terms" };
    case "applicants":
    case "campaign":
    case "admin_deal":
      return { type: target.type, id };
    case "applications":
    case "payments":
    case "profile":
    case "admin_users":
      return { type: target.type };
    default:
      // A target this version does not know opens the notifications page (see `notificationHref`).
      return { type: target?.type ?? "notifications" } as unknown as Notification["target"];
  }
}

export function toNotification(n: Schemas["NotificationView"]): Notification {
  return {
    id: n.id ?? "",
    userId: n.userId ?? "",
    kind: (n.kind ?? "") as NotificationKind,
    topic: (n.topic ?? "account") as Notification["topic"],
    createdAt: n.createdAt ?? "",
    readAt: n.readAt ?? null,
    actorName: n.actorName ?? null,
    campaignId: n.campaignId ?? null,
    campaignTitle: n.campaignTitle ?? null,
    dealId: n.dealId ?? null,
    amount: n.amount ?? null,
    count: n.count ?? null,
    detail: n.detail ?? null,
    target: toTarget(n.target),
  };
}

function toPrefs(prefs: Schemas["PrefsView"]): NotificationPrefs {
  return {
    applications: prefs.applications ?? true,
    terms: prefs.terms ?? true,
    deliverables: prefs.deliverables ?? true,
    payments: prefs.payments ?? true,
    messages: prefs.messages ?? true,
  };
}

/** The bell and the Notifications page (THE-22 N-04, N-05). The API writes the notices. */
export const notifications: DataSource["notifications"] = {
  async list(query = {}): Promise<Page<Notification>> {
    const page = await unwrap(api.GET("/api/v1/me/notifications", { params: { query: { page: query.page, pageSize: query.pageSize } }, headers: authHeaders() }));
    return {
      items: (page.items ?? []).map(toNotification),
      total: page.total ?? 0,
      page: page.page ?? 1,
      pageSize: page.pageSize ?? 0,
      pageCount: page.pageCount ?? 0,
    };
  },
  async unreadCount() {
    return (await unwrap(api.GET("/api/v1/me/notifications/unread-count", { headers: authHeaders() }))).count ?? 0;
  },
  async markRead(notificationId) {
    await unwrap(api.POST("/api/v1/me/notifications/{id}/read", { params: { path: { id: notificationId } }, headers: authHeaders() }));
  },
  async markAllRead() {
    await unwrap(api.POST("/api/v1/me/notifications/read-all", { headers: authHeaders() }));
  },
};

/** The email switches in Settings (THE-22 N-09); the rest of `settings` is in `settings.ts`. */
export const notificationSettings: Pick<DataSource["settings"], "getNotificationPrefs" | "setNotificationPrefs"> = {
  async getNotificationPrefs() {
    return toPrefs(await unwrap(api.GET("/api/v1/me/notification-prefs", { headers: authHeaders() })));
  },
  async setNotificationPrefs(prefs) {
    return toPrefs(await unwrap(api.PUT("/api/v1/me/notification-prefs", { headers: authHeaders(), body: prefs })));
  },
};
