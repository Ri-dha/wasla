import type { components } from "@/lib/api/schema";
import type { AccountDocument, AdminUserRow, FileRef, Page, User } from "../types";

type Schemas = components["schemas"];

export function toFileRef(file: Schemas["FileView"]): FileRef {
  return {
    id: file.id ?? "",
    name: file.name ?? "",
    contentType: file.contentType ?? "application/octet-stream",
    size: file.size ?? 0,
    url: file.url ?? "",
  };
}

export function toAccountDocument(document: Schemas["DocumentView"]): AccountDocument {
  return {
    id: document.id ?? "",
    userId: document.userId ?? "",
    kind: document.kind ?? "NATIONAL_ID",
    file: toFileRef(document.file ?? {}),
    decision: document.decision ?? "pending",
    note: document.note ?? null,
    uploadedAt: document.uploadedAt ?? "",
    decidedAt: document.decidedAt ?? null,
    decidedByUserId: document.decidedByUserId ?? null,
  };
}

export function toUser(user: Schemas["UserView"] | Schemas["AdminUserView"]): User {
  return {
    id: user.id ?? "",
    email: user.email ?? "",
    displayName: user.displayName ?? "",
    role: user.role ?? "CREATOR",
    status: "status" in user && user.status ? user.status : "active",
    reviewStatus: user.reviewStatus ?? "pending",
    emailVerified: user.emailVerified ?? false,
    locale: user.locale ?? "ar",
    createdAt: user.createdAt ?? "",
    passwordChangedAt: "passwordChangedAt" in user && user.passwordChangedAt ? user.passwordChangedAt : "",
    pendingEmail: "pendingEmail" in user && user.pendingEmail ? user.pendingEmail : null,
    googleLinked: false,
    brandId: null,
    creatorId: null,
    notificationPrefs: { applications: false, terms: false, deliverables: false, payments: false, messages: false },
  };
}

export function toAdminUserRow(row: Schemas["AdminUserRow"]): AdminUserRow {
  const user = toUser(row.user ?? {});
  return {
    user,
    name: row.name ?? user.displayName,
    image: row.image ? toFileRef(row.image) : null,
    document: row.document ? toAccountDocument(row.document) : null,
    hasConnectedAccount: row.hasConnectedAccount ?? null,
  };
}

export function toAdminUserPage(page: Schemas["UserPage"]): Page<AdminUserRow> {
  return {
    items: (page.items ?? []).map(toAdminUserRow),
    total: page.total ?? 0,
    page: page.page ?? 1,
    pageSize: page.pageSize ?? 0,
    pageCount: page.pageCount ?? 0,
  };
}
