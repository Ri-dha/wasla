"use client";

import Link from "next/link";
import type { ReactNode } from "react";
import { PageContainer } from "@/components/layout/PageContainer";
import { PageHeader } from "@/components/layout/PageHeader";
import { StatRow } from "@/components/layout/StatRow";
import { ProgressRows, type ProgressRow } from "@/components/reports/charts/ProgressRows";
import { useFormat } from "@/components/reports/format";
import { InitialsAvatar } from "@/components/shared/InitialsAvatar";
import { WarningIcon } from "@/components/shared/icons";
import { Card } from "@/components/ui/card";
import { useI18n, type I18nKey } from "@/i18n/I18nProvider";
import { getDataSource, textOf, type AdminOverview as Overview, type AdminUserRow, type DealState, type DealSummary } from "@/lib/data";
import { useData } from "@/lib/data/hooks";
import { routes } from "@/lib/routes";
import { cn } from "@/lib/utils";
import { ErrorAlert, ROLE_LABEL, useRelativeDay } from "./adminBits";

const DEAL_STATES: { state: DealState; label: I18nKey; tone: ProgressRow["tone"] }[] = [
  { state: "negotiating", label: "status.deal_negotiating", tone: "warning" },
  { state: "active", label: "status.deal_active", tone: "success" },
  { state: "in_review", label: "status.deal_in_review", tone: "info" },
  { state: "completed", label: "status.deal_completed", tone: "info" },
  { state: "cancelled", label: "status.deal_cancelled", tone: "neutral" },
  { state: "disputed", label: "status.deal_disputed", tone: "error" },
];

/** The admin's overview (/admin): counts across the platform and what is waiting for an admin. */
export function AdminOverview() {
  const { t } = useI18n();
  const format = useFormat();
  const ds = getDataSource();
  const overview = useData("admin-overview", () => ds.admin.overview());
  const data = overview.data;

  return (
    <PageContainer>
      <PageHeader
        title={t("pages.adminOverview")}
        description={data ? t("adminOverview.description", { gate: format.number(data.pilotGate) }) : undefined}
      />
      {overview.error && !data ? (
        <ErrorAlert error={overview.error} />
      ) : !data ? (
        <div role="status" aria-label={t("common.loading")} className="flex flex-col gap-6">
          <div className="h-28 w-full skeleton" />
          <div className="grid gap-4 md:grid-cols-2">
            <div className="h-80 skeleton" />
            <div className="h-80 skeleton" />
          </div>
        </div>
      ) : (
        <OverviewBody data={data} />
      )}
    </PageContainer>
  );
}

function OverviewBody({ data }: { data: Overview }) {
  const { t, locale } = useI18n();
  const format = useFormat();

  return (
    <>
      <StatRow
        stats={[
          {
            label: t("adminOverview.statUsers"),
            value: format.number(data.users.total),
            hint: t("adminOverview.statUsersHint", { brands: format.number(data.users.brands), creators: format.number(data.users.creators) }),
          },
          { label: t("adminOverview.statOpenCampaigns"), value: format.number(data.campaigns.open), hint: t("adminOverview.statDrafts", { count: format.number(data.campaigns.drafts) }) },
          {
            label: t("adminOverview.statSigned"),
            value: t("adminOverview.xOfY", { x: format.number(data.signedContracts), y: format.number(data.pilotGate) }),
            hint: t("adminOverview.statPilotGate"),
          },
          {
            label: t("adminOverview.statDisputes"),
            value: <span className={cn(data.disputes.open > 0 && "text-error")}>{format.number(data.disputes.open)}</span>,
            hint: data.disputes.open > 0 ? t("adminOverview.statOldest", { days: format.number(data.disputes.oldestDays) }) : t("adminOverview.statNoDisputes"),
          },
        ]}
      />
      <div className="grid grid-cols-1 items-start gap-4 md:grid-cols-2 [&>*]:min-w-0">
        <Card className="gap-3.5">
          <h2 className="text-lg font-semibold">{t("adminOverview.dealsByState")}</h2>
          <ProgressRows
            ariaLabel={t("adminOverview.dealsByState")}
            rows={DEAL_STATES.map(({ state, label, tone }) => ({
              label: t(label),
              value: data.dealsByState[state],
              valueLabel: format.number(data.dealsByState[state]),
              tone,
            }))}
            empty={<p className="text-base-content/70">{t("adminOverview.noDeals")}</p>}
          />
          <Link href={routes.adminDeals(locale)} className="inline-flex min-h-11 items-center self-start link text-sm font-semibold link-primary link-hover">
            {t("adminOverview.allDeals")}
          </Link>
        </Card>
        <div className="flex flex-col gap-4">
          <QueueCard
            title={t("adminOverview.disputesWaiting")}
            allHref={routes.adminDeals(locale)}
            allLabel={t("adminOverview.allDeals")}
            empty={t("adminOverview.noDisputes")}
            items={data.disputesWaiting.map((deal) => (
              <DisputeItem key={deal.deal.id} deal={deal} />
            ))}
          />
          <QueueCard
            title={t("adminOverview.accountsToReview")}
            allHref={routes.adminUsers(locale)}
            allLabel={t("adminOverview.allUsers")}
            empty={t("adminOverview.noAccounts")}
            items={data.accountsToReview.map((row) => (
              <AccountItem key={row.user.id} row={row} />
            ))}
          />
        </div>
      </div>
    </>
  );

}

function DisputeItem({ deal }: { deal: DealSummary }) {
  const { t, locale } = useI18n();
  const relativeDay = useRelativeDay();
  const brand = textOf(deal.brand, "name", locale);
  const creator = textOf(deal.creator, "displayName", locale);
  const dispute = deal.deal.dispute;
  return (
    <li className="flex items-center gap-3 py-3">
      <span aria-hidden="true" className="flex size-11 flex-none items-center justify-center rounded-full bg-error/10 text-error">
        <WarningIcon />
      </span>
      <div className="min-w-0 flex-1">
        <div className="font-semibold">{t("adminCommon.dealParties", { brand, creator })}</div>
        {dispute && (
          <div className="text-sm text-base-content/70">
            {dispute.raisedBy === "creator" ? t("adminOverview.raisedByCreator") : t("adminOverview.raisedByBrand")} · {relativeDay(dispute.raisedAt, { always: true })}
            <span dir="auto" className="line-clamp-2">{dispute.reason}</span>
          </div>
        )}
      </div>
      <Link
        href={routes.adminDeal(locale, deal.deal.id)}
        className="btn min-h-11 btn-outline btn-sm"
        aria-label={t("adminOverview.openDispute", { brand, creator })}
      >
        {t("adminOverview.open")}
      </Link>
    </li>
  );
}

function AccountItem({ row }: { row: AdminUserRow }) {
  const { t, locale } = useI18n();
  const relativeDay = useRelativeDay();
  const facts = [
    t(ROLE_LABEL[row.user.role]),
    t("adminOverview.signedUp", { when: relativeDay(row.user.createdAt) }),
    row.hasConnectedAccount === false ? t("adminOverview.noConnectedAccount") : null,
    row.document ? null : t("adminOverview.noDocument"),
  ].filter(Boolean);
  return (
    <li className="flex items-center gap-3 py-3">
      <InitialsAvatar name={row.name} shape={row.user.role === "BRAND" ? "brand" : "person"} />
      <div className="min-w-0 flex-1">
        <div className="font-semibold">{row.name}</div>
        <div className="text-sm text-base-content/70">{facts.join(" · ")}</div>
      </div>
      <Link href={routes.adminUser(locale, row.user.id)} className="btn min-h-11 btn-outline btn-sm" aria-label={t("adminOverview.reviewAccount", { name: row.name })}>
        {t("adminOverview.review")}
      </Link>
    </li>
  );
}

function QueueCard({ title, allHref, allLabel, empty, items }: { title: string; allHref: string; allLabel: string; empty: string; items: ReactNode[] }) {
  return (
    <Card className="gap-1">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <h2 className="text-lg font-semibold">{title}</h2>
        <Link href={allHref} className="inline-flex min-h-11 items-center link text-sm font-semibold link-primary link-hover">
          {allLabel}
        </Link>
      </div>
      {items.length === 0 ? <p className="py-3 text-base-content/70">{empty}</p> : <ul className="divide-y divide-base-300">{items}</ul>}
    </Card>
  );
}
