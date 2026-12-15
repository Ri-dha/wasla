"use client";

import type { ReactNode } from "react";
import { CheckIcon, WarningIcon } from "@/components/shared/icons";
import { StatusBadge } from "@/components/shared/StatusBadge";
import { useFormat, daysSince } from "@/components/reports/format";
import { useI18n, type I18nKey } from "@/i18n/I18nProvider";
import type { AdminUserRow, DataError, Role } from "@/lib/data";

export const ROLE_LABEL: Record<Role, I18nKey> = {
  BRAND: "adminCommon.roleBrand",
  CREATOR: "adminCommon.roleCreator",
  ADMIN: "adminCommon.roleAdmin",
};

/** "Today", "Yesterday", "4 days ago" for recent days, else the date. */
export function useRelativeDay() {
  const { t } = useI18n();
  const format = useFormat();
  return (iso: string, options: { always?: boolean } = {}): string => {
    const days = daysSince(iso);
    if (days <= 0) return t("adminCommon.today");
    if (days === 1) return t("adminCommon.yesterday");
    if (days < 7 || options.always) return t("adminCommon.daysAgo", { days: format.number(days) });
    return format.dayYear(iso);
  };
}

export function ErrorAlert({ error, children }: { error: DataError; children?: ReactNode }) {
  const { tError } = useI18n();
  return (
    <div role="alert" className="alert alert-error alert-soft text-sm">
      <WarningIcon className="flex-none" />
      <span>{tError(error.code)}</span>
      {children}
    </div>
  );
}

export function SuccessAlert({ children }: { children: ReactNode }) {
  return (
    <div role="status" className="alert alert-success alert-soft text-sm">
      <CheckIcon className="flex-none" />
      <span>{children}</span>
    </div>
  );
}

/** One badge for where an account stands: suspended, waiting for review, rejected, or active and verified. */
export function AccountStatus({ row }: { row: AdminUserRow }) {
  const { t } = useI18n();
  const { user } = row;
  if (user.status === "suspended") return <StatusBadge kind="user" state="suspended" />;
  if (user.role === "ADMIN") return <StatusBadge kind="user" state="active" />;
  if (user.reviewStatus === "pending") return <span className="badge badge-soft whitespace-nowrap badge-warning">{t("adminUsers.statusNeedsReview")}</span>;
  if (user.reviewStatus === "rejected") return <span className="badge badge-soft whitespace-nowrap badge-error">{t("adminUsers.statusRejected")}</span>;
  return <span className="badge badge-soft whitespace-nowrap badge-success">{t("adminUsers.statusVerified")}</span>;
}

export function TableSkeleton() {
  const { t } = useI18n();
  return <div role="status" aria-label={t("common.loading")} className="h-72 w-full skeleton" />;
}
