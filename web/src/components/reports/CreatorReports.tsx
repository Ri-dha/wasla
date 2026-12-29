"use client";

import Link from "next/link";
import { useState } from "react";
import { EmptyState } from "@/components/layout/EmptyState";
import { PageContainer } from "@/components/layout/PageContainer";
import { PageHeader } from "@/components/layout/PageHeader";
import { StatRow } from "@/components/layout/StatRow";
import { InitialsAvatar } from "@/components/shared/InitialsAvatar";
import { Money } from "@/components/shared/Money";
import { useI18n } from "@/i18n/I18nProvider";
import { getDataSource, hasPostStats, textOf, type CreatorReport, type CreatorReportBrandRow, type CreatorReportPostRow, type ReportFilter } from "@/lib/data";
import { useData } from "@/lib/data/hooks";
import { useCreatorStats } from "@/lib/data/platforms";
import { baghdadToday } from "@/lib/format";
import { formatIqd } from "@/lib/money";
import { routes } from "@/lib/routes";
import { cn } from "@/lib/utils";
import { BarChart } from "./charts/BarChart";
import { LineChart } from "./charts/LineChart";
import { useFormat } from "./format";
import {
  ChartCard,
  ChartEmpty,
  Muted,
  PLATFORM_LABEL,
  PlatformSelect,
  ReportError,
  ReportFilterBar,
  ReportLoading,
  ReportPrintStyles,
  ReportTable,
  TYPE_LABEL,
  type ReportColumn,
} from "./reportBits";

/** The creator's reports (/reports): earnings, sponsored posts and audience growth. */
export function CreatorReports() {
  const { t, locale } = useI18n();
  const ds = getDataSource();
  const [filter, setFilter] = useState<ReportFilter>({});
  const report = useData("reports-creator", () => ds.reports.creator(filter), [JSON.stringify(filter)]);
  // Follower growth needs a platform that can be connected; a post's own numbers are still demo-only.
  const accountStats = useCreatorStats().on;

  return (
    <PageContainer>
      <ReportPrintStyles />
      <PageHeader
        title={t("pages.creatorReports")}
        description={t(hasPostStats ? "reportsCreator.description" : accountStats ? "reportsCreator.descriptionFollowers" : "reportsCreator.descriptionNoStats")}
      />
      <ReportFilterBar filter={filter} onChange={setFilter} range={report.data?.range}>
        <PlatformSelect value={filter.platform} onChange={(platform) => setFilter({ ...filter, platform })} />
      </ReportFilterBar>
      {report.error && report.data && <ReportError error={report.error} />}
      {report.error && !report.data ? (
        <ReportError error={report.error} />
      ) : !report.data ? (
        <ReportLoading />
      ) : report.data.byBrand.length === 0 && (!accountStats || report.data.followers.length === 0) ? (
        <EmptyState
          title={t("reportsCreator.emptyTitle")}
          description={t(accountStats ? "reportsCreator.emptyBody" : "reportsCreator.emptyBodyNoStats")}
          action={
            <Link href={routes.campaigns(locale)} className="btn min-h-11 btn-outline">
              {t("reportsCreator.emptyAction")}
            </Link>
          }
        />
      ) : (
        <CreatorReportBody report={report.data} />
      )}
    </PageContainer>
  );
}

function CreatorReportBody({ report }: { report: CreatorReport }) {
  const { t, locale } = useI18n();
  const accountStats = useCreatorStats().on;
  const format = useFormat();
  const { summary, totals } = report;
  const none = <Muted>{t("reportsCommon.none")}</Muted>;
  const ofPaid = (row: { paidOnTime: number; paymentsPaid: number }) =>
    row.paymentsPaid === 0 ? none : t("reportsCommon.xOfY", { x: format.number(row.paidOnTime), y: format.number(row.paymentsPaid) });

  const months = report.earningsByMonth.map((point) => ({
    label: format.monthShort(point.month),
    value: point.amount,
    title: t("reportsCommon.reading", { label: format.monthLong(point.month), value: formatIqd(point.amount, locale) }),
    valueLabel: format.compact(point.amount),
  }));

  const brandName = (row: { brand: CreatorReportBrandRow["brand"] }) => textOf(row.brand, "name", locale);
  const brandColumns: ReportColumn<CreatorReportBrandRow>[] = [
    {
      id: "brand",
      header: t("reportsCommon.brand"),
      rowHeader: true,
      cell: (row) => (
        <span className="flex items-center gap-3">
          <InitialsAvatar name={brandName(row)} shape="brand" size="sm" />
          {brandName(row)}
        </span>
      ),
      csv: brandName,
      total: t("reportsCommon.total"),
      csvTotal: t("reportsCommon.total"),
    },
    { id: "deals", header: t("reportsCommon.deals"), numeric: true, cell: (row) => format.number(row.deals), csv: (row) => row.deals, total: format.number(totals.deals), csvTotal: totals.deals },
    { id: "agreed", header: t("reportsCommon.agreed"), numeric: true, cell: (row) => <Money amount={row.agreed} />, csv: (row) => row.agreed, total: <Money amount={totals.agreed} />, csvTotal: totals.agreed },
    {
      id: "confirmed",
      header: t("reportsCommon.paidAndConfirmed"),
      numeric: true,
      cell: (row) => <Money amount={row.confirmed} />,
      csv: (row) => row.confirmed,
      total: <Money amount={totals.confirmed} />,
      csvTotal: totals.confirmed,
    },
    { id: "owed", header: t("reportsCreator.colStillOwed"), numeric: true, cell: (row) => <Money amount={row.stillOwed} />, csv: (row) => row.stillOwed, total: <Money amount={totals.stillOwed} />, csvTotal: totals.stillOwed },
    {
      id: "onTime",
      header: t("reportsCommon.paidOnTime"),
      numeric: true,
      cell: ofPaid,
      csv: (row) => `${row.paidOnTime}/${row.paymentsPaid}`,
      total: ofPaid(totals),
      csvTotal: `${totals.paidOnTime}/${totals.paymentsPaid}`,
    },
  ];

  const against = (row: CreatorReportPostRow) => {
    if (row.platformNotConnected) return <Muted>{t("reportsCreator.notConnected", { platform: t(PLATFORM_LABEL[row.platform]) })}</Muted>;
    if (row.againstAverage === null) return none;
    if (row.againstAverage === 0) return t("reportsCreator.viewsSame");
    const percent = format.percent(Math.abs(row.againstAverage));
    return row.againstAverage > 0 ? t("reportsCreator.viewsAbove", { percent }) : t("reportsCreator.viewsBelow", { percent });
  };
  const postColumns: ReportColumn<CreatorReportPostRow>[] = [
    {
      id: "post",
      header: t("reportsCreator.colPost"),
      rowHeader: true,
      cell: (row) => (
        <>
          {row.title}
          <span className="block text-sm whitespace-nowrap text-base-content/70">
            {t(PLATFORM_LABEL[row.platform])} · {t(TYPE_LABEL[row.type])}
          </span>
        </>
      ),
      csv: (row) => row.title,
    },
    { id: "brand", header: t("reportsCommon.brand"), cell: brandName, csv: brandName },
    { id: "posted", header: t("reportsCommon.posted"), numeric: true, cell: (row) => (row.postedAt ? format.day(row.postedAt) : none), csv: (row) => (row.postedAt ? baghdadToday(new Date(row.postedAt)) : undefined) },
    {
      id: "views",
      header: t("reportsCommon.views"),
      numeric: true,
      hidden: !hasPostStats,
      cell: (row) => (row.views === null ? <Muted>{t("reportsCommon.notAvailable")}</Muted> : format.number(row.views)),
      csv: (row) => row.views,
    },
    { id: "engagement", header: t("reportsCommon.engagement"), numeric: true, hidden: !hasPostStats, cell: (row) => (row.engagement === null ? none : format.percent(row.engagement)), csv: (row) => row.engagement },
    { id: "against", header: t("reportsCreator.colAgainst"), hidden: !hasPostStats, cell: against, csv: (row) => row.againstAverage },
  ];

  return (
    <>
      <StatRow
        stats={[
          { label: t("reportsCreator.statEarned"), value: <Money amount={summary.earned} />, hint: t("reportsCommon.payments", { count: format.number(summary.paymentsConfirmed) }) },
          {
            label: t("reportsCreator.statOwed"),
            value: <Money amount={summary.stillOwed} />,
            hint: summary.overdue > 0 ? <>{t("reportsCreator.statOverdue")} <Money amount={summary.overdue} /></> : t("reportsCreator.statNoneOverdue"),
            tone: summary.overdue > 0 ? "error" : "default",
          },
          {
            label: t("reportsCommon.dealsCompleted"),
            value: t("reportsCommon.xOfY", { x: format.number(summary.dealsCompleted), y: format.number(summary.dealsTotal) }),
            hint: t("reportsCreator.statWithBrands", { count: format.number(summary.brands) }),
          },
          {
            label: t("reportsCreator.statOnTime"),
            value: summary.delivered === 0 ? none : t("reportsCommon.xOfY", { x: format.number(summary.deliveredOnTime), y: format.number(summary.delivered) }),
            hint: t("reportsCreator.statDeliverables"),
          },
          {
            label: t("reportsCreator.statDaysToBePaid"),
            value: summary.avgDaysToBePaid === null ? none : format.number(summary.avgDaysToBePaid),
            hint: t("reportsCreator.statDaysLate", { days: format.number(summary.avgDaysLate) }),
          },
        ]}
      />
      <div className={cn("grid grid-cols-1 gap-4", accountStats && "md:grid-cols-2")}>
        <ChartCard
          title={t("reportsCreator.earningsByMonth")}
          subtitle={t("reportsCreator.earningsByMonthHint")}
          numbers={summary.earned > 0 ? report.earningsByMonth.map((point) => ({ label: format.monthYear(point.month), value: <Money amount={point.amount} /> })) : undefined}
        >
          <BarChart
            bars={months}
            ariaLabel={t("reportsCommon.chartLabel", { title: t("reportsCreator.earningsByMonth"), readings: format.list(months.map((bar) => bar.title)) })}
            empty={<ChartEmpty>{t("reportsCreator.earningsEmpty")}</ChartEmpty>}
          />
        </ChartCard>
        {accountStats && report.followers.length === 0 && (
          <ChartCard title={t("reportsCreator.followersTitle")} subtitle={t("reportsCreator.followersHint")}>
            <ChartEmpty>
              <span>
                {t("reportsCreator.followersNone")}{" "}
                <Link href={routes.profile(locale)} className="link link-primary">
                  {t("reportsCreator.followersConnect")}
                </Link>
              </span>
            </ChartEmpty>
          </ChartCard>
        )}
        {(accountStats ? report.followers : []).map((series) => {
          const platform = t(PLATFORM_LABEL[series.platform]);
          const points = series.history.map((point) => ({
            label: format.monthShort(point.month),
            value: point.followers,
            title: t("reportsCommon.reading", { label: format.monthLong(point.month), value: format.number(point.followers) }),
            valueLabel: format.number(point.followers),
          }));
          const first = series.history[0];
          const last = series.history[series.history.length - 1];
          return (
            <ChartCard
              key={series.platform}
              title={t("reportsCreator.followersOf", { platform })}
              subtitle={t("reportsCreator.followersHint")}
              badge={
                points.length >= 2 ? (
                  <span className={cn("badge badge-soft whitespace-nowrap", series.change > 0 ? "badge-success" : series.change < 0 ? "badge-error" : "badge-ghost")}>
                    {t("reportsCreator.followersChange", { change: format.signed(series.change), count: format.number(points.length) })}
                  </span>
                ) : undefined
              }
              numbers={points.length >= 2 ? series.history.map((point) => ({ label: format.monthYear(point.month), value: format.number(point.followers) })) : undefined}
            >
              <LineChart
                points={points}
                ariaLabel={
                  points.length >= 2
                    ? t("reportsCreator.followersLabel", {
                        platform,
                        from: format.number(first.followers),
                        fromMonth: format.monthLong(first.month),
                        to: format.number(last.followers),
                        toMonth: format.monthLong(last.month),
                      })
                    : platform
                }
                empty={<ChartEmpty>{t("reportsCreator.followersTooFew")}</ChartEmpty>}
              />
            </ChartCard>
          );
        })}
      </div>
      <ReportTable
        title={t("reportsCreator.byBrand")}
        columns={brandColumns}
        rows={report.byBrand}
        rowKey={(row) => row.brand.id}
        csvName="wasla-earnings-by-brand"
        empty={<ChartEmpty>{t("reportsCreator.byBrandEmpty")}</ChartEmpty>}
      />
      <ReportTable
        title={t("reportsCreator.posts")}
        columns={postColumns}
        rows={report.posts}
        rowKey={(row) => row.deliverableId}
        csvName="wasla-sponsored-posts"
        empty={<ChartEmpty>{t("reportsCreator.postsEmpty")}</ChartEmpty>}
        note={t(hasPostStats ? "reportsCreator.footnote" : "reportsCreator.footnoteNoStats")}
      />
    </>
  );
}
