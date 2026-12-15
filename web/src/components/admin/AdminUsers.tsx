"use client";

import { useRouter, useSearchParams } from "next/navigation";
import { useState } from "react";
import { useFormat } from "@/components/reports/format";
import { EmptyState } from "@/components/layout/EmptyState";
import { PageContainer } from "@/components/layout/PageContainer";
import { PageHeader } from "@/components/layout/PageHeader";
import { DataTable, type Column } from "@/components/shared/DataTable";
import { InitialsAvatar } from "@/components/shared/InitialsAvatar";
import { Pagination } from "@/components/shared/Pagination";
import { Button } from "@/components/ui/button";
import { useI18n, type I18nKey } from "@/i18n/I18nProvider";
import { getDataSource, type AccountDocument, type AdminUserRow, type AdminUserStatusFilter, type Role } from "@/lib/data";
import { useData } from "@/lib/data/hooks";
import { routes } from "@/lib/routes";
import { AccountStatus, ErrorAlert, ROLE_LABEL, TableSkeleton, useRelativeDay } from "./adminBits";
import { UserReviewDialog, type ReviewIntent } from "./UserReviewDialog";

const ROLES: Role[] = ["BRAND", "CREATOR", "ADMIN"];
const STATUSES: { value: AdminUserStatusFilter; label: I18nKey }[] = [
  { value: "active", label: "adminUsers.filterActive" },
  { value: "suspended", label: "adminUsers.filterSuspended" },
  { value: "needs_review", label: "adminUsers.filterNeedsReview" },
];

/** What the Documents column says, per document kind and decision. */
export const DOCUMENT_TEXT: Record<AccountDocument["kind"], Record<AccountDocument["decision"], I18nKey>> = {
  TRADE_LICENCE: { pending: "adminUsers.docLicencePending", approved: "adminUsers.docLicenceApproved", rejected: "adminUsers.docLicenceRejected" },
  NATIONAL_ID: { pending: "adminUsers.docIdPending", approved: "adminUsers.docIdApproved", rejected: "adminUsers.docIdRejected" },
};

/** Users and account reviews (/admin/users). `?user=<id>` opens that account's review dialog. */
export function AdminUsers() {
  const { t, locale } = useI18n();
  const ds = getDataSource();
  const router = useRouter();
  const selectedId = useSearchParams().get("user");
  const relativeDay = useRelativeDay();
  const format = useFormat();

  const [text, setText] = useState("");
  const [role, setRole] = useState<Role | "">("");
  const [status, setStatus] = useState<AdminUserStatusFilter | "">("");
  const [page, setPage] = useState(1);
  const [intent, setIntent] = useState<ReviewIntent>(null);

  const users = useData(
    "admin-users",
    () => ds.admin.listUsers({ text: text.trim() || undefined, role: role || undefined, status: status || undefined, page }),
    [text, role, status, page],
  );

  const open = (userId: string, next: ReviewIntent = null) => {
    setIntent(next);
    router.replace(routes.adminUser(locale, userId), { scroll: false });
  };
  const close = () => {
    setIntent(null);
    router.replace(routes.adminUsers(locale), { scroll: false });
  };

  const columns: Column<AdminUserRow>[] = [
    {
      id: "name",
      header: t("adminUsers.colName"),
      rowHeader: true,
      cell: (row) => (
        <button type="button" className="flex min-h-9 items-center gap-3 text-start font-semibold whitespace-nowrap hover:underline" onClick={() => open(row.user.id)}>
          <InitialsAvatar name={row.name} shape={row.user.role === "BRAND" ? "brand" : "person"} size="sm" />
          {row.name}
        </button>
      ),
    },
    { id: "email", header: t("adminUsers.colEmail"), cell: (row) => <bdi dir="ltr">{row.user.email}</bdi> },
    { id: "role", header: t("adminUsers.colRole"), cell: (row) => t(ROLE_LABEL[row.user.role]) },
    { id: "joined", header: t("adminUsers.colJoined"), numeric: true, cell: (row) => relativeDay(row.user.createdAt) },
    {
      id: "documents",
      header: t("adminUsers.colDocuments"),
      cell: (row) => {
        if (!row.document) return <span className="text-base-content/70">{t("adminUsers.docNone")}</span>;
        const label = t(DOCUMENT_TEXT[row.document.kind][row.document.decision]);
        if (row.document.decision === "approved") return <span className="whitespace-nowrap">{label}</span>;
        return (
          <button
            type="button"
            className={row.document.decision === "rejected" ? "min-h-9 text-start link whitespace-nowrap text-error" : "min-h-9 text-start link whitespace-nowrap link-primary"}
            onClick={() => open(row.user.id)}
          >
            {label}
          </button>
        );
      },
    },
    { id: "status", header: t("adminUsers.colStatus"), cell: (row) => <AccountStatus row={row} /> },
    {
      id: "actions",
      header: t("adminUsers.colActions"),
      cell: (row) => {
        const { user } = row;
        const toReview = user.status === "active" && user.reviewStatus === "pending" && user.role !== "ADMIN";
        return (
          <div className="flex flex-nowrap gap-1.5">
            <Button variant={toReview ? "default" : "outline"} size="sm" onClick={() => open(user.id)} aria-label={t("adminUsers.openAccount", { name: row.name })}>
              {toReview ? t("adminUsers.review") : t("adminUsers.open")}
            </Button>
            {user.role !== "ADMIN" && user.status === "active" && (
              <Button variant="ghost" size="sm" onClick={() => open(user.id, "suspend")} aria-label={t("adminUsers.suspendNamed", { name: row.name })}>
                {t("adminUsers.suspend")}
              </Button>
            )}
            {user.status === "suspended" && (
              <Button variant="ghost" size="sm" onClick={() => open(user.id, "lift")} aria-label={t("adminUsers.liftNamed", { name: row.name })}>
                {t("adminUsers.lift")}
              </Button>
            )}
          </div>
        );
      },
    },
  ];

  return (
    <PageContainer>
      <PageHeader title={t("pages.adminUsers")} description={t("adminUsers.description")} />
      <div className="flex flex-wrap items-center gap-3">
        <input
          type="search"
          className="input h-11 max-w-[360px] min-w-0 flex-[1_1_240px]"
          placeholder={t("adminUsers.searchPlaceholder")}
          aria-label={t("adminUsers.search")}
          value={text}
          onChange={(event) => {
            setText(event.target.value);
            setPage(1);
          }}
        />
        <select
          className="select h-11 w-auto"
          aria-label={t("adminUsers.colRole")}
          value={role}
          onChange={(event) => {
            setRole(event.target.value as Role | "");
            setPage(1);
          }}
        >
          <option value="">{t("adminUsers.allRoles")}</option>
          {ROLES.map((value) => (
            <option key={value} value={value}>
              {t(ROLE_LABEL[value])}
            </option>
          ))}
        </select>
        <select
          className="select h-11 w-auto"
          aria-label={t("adminUsers.colStatus")}
          value={status}
          onChange={(event) => {
            setStatus(event.target.value as AdminUserStatusFilter | "");
            setPage(1);
          }}
        >
          <option value="">{t("adminUsers.allStatuses")}</option>
          {STATUSES.map(({ value, label }) => (
            <option key={value} value={value}>
              {t(label)}
            </option>
          ))}
        </select>
        {users.data && <span className="ms-auto text-sm text-base-content/70">{t("adminUsers.count", { count: format.number(users.data.total) })}</span>}
      </div>
      {users.error && !users.data ? (
        <ErrorAlert error={users.error} />
      ) : !users.data ? (
        <TableSkeleton />
      ) : (
        <>
          <DataTable
            columns={columns}
            rows={users.data.items}
            rowKey={(row) => row.user.id}
            caption={t("pages.adminUsers")}
            empty={<EmptyState title={t("adminUsers.emptyTitle")} description={t("adminUsers.emptyBody")} />}
          />
          <p className="text-sm text-base-content/70">{t("adminUsers.footnote")}</p>
          <Pagination page={users.data.page} pageCount={users.data.pageCount} onPageChange={setPage} className="self-center" />
        </>
      )}
      {selectedId && <UserReviewDialog key={selectedId} userId={selectedId} intent={intent} onClose={close} onChanged={() => void users.reload()} />}
    </PageContainer>
  );
}
