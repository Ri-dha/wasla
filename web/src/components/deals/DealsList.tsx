"use client";

import Link from "next/link";
import { useState } from "react";
import { EmptyState } from "@/components/layout/EmptyState";
import { PageContainer } from "@/components/layout/PageContainer";
import { PageHeader } from "@/components/layout/PageHeader";
import { DataTable, type Column } from "@/components/shared/DataTable";
import { FileIcon } from "@/components/shared/icons";
import { InitialsAvatar } from "@/components/shared/InitialsAvatar";
import { Money } from "@/components/shared/Money";
import { StatusBadge } from "@/components/shared/StatusBadge";
import { buttonVariants } from "@/components/ui/button";
import { useI18n } from "@/i18n/I18nProvider";
import { useAuth } from "@/lib/auth/AuthProvider";
import { getDataSource, textOf, type DealNextStep, type DealSummary, type DealTab } from "@/lib/data";
import { useData, usePolling } from "@/lib/data/hooks";
import { routes } from "@/lib/routes";
import { cn } from "@/lib/utils";
import { PAYMENT_ANCHOR, SUBMIT_ANCHOR, partyNames, useDealFormat } from "./format";
import { ErrorNote } from "./parts";

const TABS: DealTab[] = ["all", "negotiating", "active", "in_review", "completed", "cancelled_or_disputed"];

/** Steps the viewer has to take themselves, with the deal tab where they take them. */
const ACTIONS: Partial<Record<DealNextStep, { tab: "terms" | "work"; style: "primary" | "outline" | "overdue"; anchor?: string }>> = {
  review_terms: { tab: "terms", style: "outline" },
  review_deliverable: { tab: "work", style: "primary" },
  submit_deliverable: { tab: "work", style: "primary", anchor: SUBMIT_ANCHOR },
  mark_payment: { tab: "work", style: "outline", anchor: PAYMENT_ANCHOR },
  confirm_payment: { tab: "work", style: "primary", anchor: PAYMENT_ANCHOR },
  payment_overdue: { tab: "work", style: "overdue", anchor: PAYMENT_ANCHOR },
};

const LIST_REFRESH_MS = 60_000;

/** The signed-in brand's or creator's deals (/deals). */
export function DealsList() {
  const { t, locale } = useI18n();
  const { user } = useAuth();
  const ds = getDataSource();
  const format = useDealFormat();
  const [tab, setTab] = useState<DealTab>("all");
  const { data, loading, error, reload } = useData("deals", () => ds.deals.list(tab), [tab]);
  // Unread counts change while the list is open.
  usePolling(() => void reload(), LIST_REFRESH_MS);
  const isCreator = user?.role === "CREATOR";

  const hrefFor = (row: DealSummary, target?: "terms" | "work") => {
    const where = target ?? (row.deal.state === "negotiating" || row.deal.state === "cancelled" ? "terms" : "work");
    return where === "terms" ? routes.deal(locale, row.deal.id) : routes.dealWork(locale, row.deal.id);
  };

  const columns: Column<DealSummary>[] = [
    {
      id: "party",
      header: isCreator ? t("dealsList.colBrand") : t("dealsList.colCreator"),
      rowHeader: true,
      cell: (row) => {
        const names = partyNames(row, locale);
        const name = isCreator ? names.brand : names.creator;
        return (
          <span className="flex items-center gap-3">
            <InitialsAvatar name={name} shape={isCreator ? "brand" : "person"} size="sm" />
            <Link href={hrefFor(row)} className="inline-flex min-h-9 items-center font-semibold hover:underline">
              {name}
            </Link>
            {row.unreadMessages > 0 && (
              <Link
                href={routes.dealMessages(locale, row.deal.id)}
                className="badge badge-primary badge-sm tabular-nums"
                aria-label={t("dealsCommon.unreadMessages", { count: format.count(row.unreadMessages) })}
                title={t("dealsCommon.unreadMessages", { count: format.count(row.unreadMessages) })}
              >
                {format.count(row.unreadMessages)}
              </Link>
            )}
          </span>
        );
      },
    },
    { id: "campaign", header: t("dealsList.colCampaign"), cell: (row) => textOf(row.campaign, "title", locale) },
    { id: "state", header: t("dealsList.colState"), cell: (row) => <StatusBadge kind="deal" state={row.deal.state} /> },
    {
      id: "deliverables",
      header: t("dealsList.colDeliverables"),
      className: "whitespace-nowrap",
      cell: (row) =>
        row.deliverablesTotal === 0
          ? t("dealsList.notStarted")
          : t("dealsList.approvedOf", {
              approved: format.count(row.deliverablesApproved),
              total: format.count(row.deliverablesTotal),
            }),
    },
    { id: "total", header: t("dealsList.colTotal"), numeric: true, cell: (row) => <Money amount={row.deal.totalPrice} /> },
    {
      id: "next",
      header: t("dealsList.colNext"),
      cell: (row) => {
        const action = ACTIONS[row.nextStep];
        const label = t(`dealsList.next_${row.nextStep}`);
        if (!action) return <span className="text-base-content/70">{label}</span>;
        return (
          <Link
            href={hrefFor(row, action.tab) + (action.anchor ? `#${action.anchor}` : "")}
            className={cn(
              buttonVariants({ size: "sm", variant: action.style === "primary" ? "default" : "outline" }),
              "whitespace-nowrap",
              action.style === "overdue" && "btn-error",
            )}
          >
            {label}
          </Link>
        );
      },
    },
  ];

  return (
    <PageContainer>
      <PageHeader title={t("pages.deals")} description={t("dealsList.description")} />
      <div role="tablist" aria-label={t("dealsList.tabsLabel")} className="tabs tabs-border flex-nowrap overflow-x-auto whitespace-nowrap">
        {TABS.map((id) => (
          <button
            key={id}
            type="button"
            role="tab"
            aria-selected={tab === id}
            className={cn("tab min-h-11 flex-nowrap", tab === id && "tab-active font-semibold")}
            onClick={() => setTab(id)}
          >
            {t(`dealsList.tab_${id}`)}
            {data && <span className="ms-1 tabular-nums">({format.count(data.counts[id])})</span>}
          </button>
        ))}
      </div>
      <ErrorNote error={error} />
      {!data && loading && (
        <div role="status" aria-label={t("common.loading")} className="flex flex-col gap-3">
          <div className="skeleton h-12 w-full" />
          <div className="skeleton h-12 w-full" />
          <div className="skeleton h-12 w-full" />
        </div>
      )}
      {data && (
        <div className={cn("transition-opacity", loading && "opacity-60")} aria-busy={loading}>
          <DataTable
            caption={t("pages.deals")}
            columns={columns}
            rows={data.rows}
            rowKey={(row) => row.deal.id}
            empty={
              <EmptyState
                icon={<FileIcon />}
                title={tab === "all" ? t("dealsList.emptyTitle") : t("dealsList.emptyTabTitle")}
                description={
                  tab === "all" ? (isCreator ? t("dealsList.emptyCreator") : t("dealsList.emptyBrand")) : t("dealsList.emptyTab")
                }
                action={
                  tab === "all" ? (
                    <Link href={routes.campaigns(locale)} className={buttonVariants({ variant: "outline" })}>
                      {isCreator ? t("dealsList.browseCampaigns") : t("dealsList.goToCampaigns")}
                    </Link>
                  ) : undefined
                }
              />
            }
          />
        </div>
      )}
    </PageContainer>
  );
}
