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
import { getDataSource, textOf, type BrandReport, type BrandReportCampaignRow, type BrandReportCreatorRow, type ReportFilter } from "@/lib/data";
import { useData } from "@/lib/data/hooks";
import { showsPostNumbers, useCreatorStats } from "@/lib/data/platforms";
import { formatIqd } from "@/lib/money";
import { routes } from "@/lib/routes";
import { cn } from "@/lib/utils";
import { BarChart } from "./charts/BarChart";
import { ProgressRows } from "./charts/ProgressRows";
import { useFormat } from "./format";
import {
  ChartCard,
  ChartEmpty,
  FilterSelect,
  Muted,
  PlatformSelect,
  ReportError,
  ReportFilterBar,
  ReportLoading,
  ReportPrintStyles,
  ReportTable,
  type ReportColumn,
} from "./reportBits";

const SECTIONS = ["overview", "by-campaign", "by-creator"] as const;
type SectionId = (typeof SECTIONS)[number];

/** The brand's reports (/reports): what the campaigns cost and what they delivered. */
export function BrandReports() {
  const { t, locale } = useI18n();
  const ds = getDataSource();
  const [filter, setFilter] = useState<ReportFilter>({});
  const [section, setSection] = useState<SectionId>("overview");
  const report = useData("reports-brand", () => ds.reports.brand(filter), [JSON.stringify(filter)]);
  // The brand's campaigns, for the campaign filter and for titles in the reader's language
  // (report rows carry the title only as it was written).
  const campaigns = useData("reports-brand-campaigns", () => ds.campaigns.listMine());
  const titles = new Map((campaigns.data?.rows ?? []).map((row) => [row.campaign.id, textOf(row.campaign, "title", locale)]));

  const sectionLabel: Record<SectionId, string> = {
    overview: t("reportsBrand.tabOverview"),
    "by-campaign": t("reportsBrand.tabByCampaign"),
    "by-creator": t("reportsBrand.tabByCreator"),
  };

  return (
    <PageContainer>
      <ReportPrintStyles />
      <PageHeader
        title={t("pages.brandReports")}
        description={t("reportsBrand.description")}
        actions={
          <nav aria-label={t("reportsBrand.sections")} className="report-no-print tabs-box tabs">
            {SECTIONS.map((id) => (
              <a
                key={id}
                href={`#${id}`}
                aria-current={section === id ? "true" : undefined}
                className={cn("tab min-h-11", section === id && "tab-active")}
                onClick={() => setSection(id)}
              >
                {sectionLabel[id]}
              </a>
            ))}
          </nav>
        }
      />
      <ReportFilterBar filter={filter} onChange={setFilter} range={report.data?.range}>
        <FilterSelect
          label={t("reportsBrand.campaign")}
          allLabel={t("reportsBrand.allCampaigns")}
          value={filter.campaignId}
          options={(campaigns.data?.rows ?? [])
            .filter((row) => row.campaign.state !== "draft")
            .map((row) => ({ value: row.campaign.id, label: textOf(row.campaign, "title", locale) }))}
          onChange={(campaignId) => setFilter({ ...filter, campaignId })}
        />
        <PlatformSelect value={filter.platform} onChange={(platform) => setFilter({ ...filter, platform })} />
      </ReportFilterBar>
      {report.error && report.data && <ReportError error={report.error} />}
      {report.error && !report.data ? (
        <ReportError error={report.error} />
      ) : !report.data ? (
        <ReportLoading />
      ) : report.data.byCampaign.length === 0 ? (
        <EmptyState
          title={t("reportsBrand.emptyTitle")}
          description={t("reportsBrand.emptyBody")}
          action={
            <Link href={routes.campaigns(locale)} className="btn min-h-11 btn-outline">
              {t("reportsBrand.emptyAction")}
            </Link>
          }
        />
      ) : (
        <BrandReportBody report={report.data} titles={titles} />
      )}
    </PageContainer>
  );
}

function BrandReportBody({ report, titles }: { report: BrandReport; titles: Map<string, string> }) {
  const { t, locale } = useI18n();
  const format = useFormat();
  const postStats = showsPostNumbers(useCreatorStats());
  const { summary, totals } = report;
  const none = <Muted>{t("reportsCommon.none")}</Muted>;
  const count = (value: number | null) => (value === null ? none : format.number(value));
  const percent = (value: number | null) => (value === null ? none : format.percent(value));
  const money = (value: number | null) => (value === null ? none : <Money amount={value} />);
  const campaignTitle = (row: BrandReportCampaignRow) => titles.get(row.campaignId) ?? row.title;
  const running = report.byCampaign.filter((row) => row.state === "open").map(campaignTitle);

  const campaignColumns: ReportColumn<BrandReportCampaignRow>[] = [
    {
      id: "campaign",
      header: t("reportsBrand.colCampaign"),
      rowHeader: true,
      cell: (row) => (
        <Link href={routes.campaignReport(locale, row.campaignId)} className="inline-flex min-h-9 items-center link font-semibold link-hover">
          {campaignTitle(row)}
        </Link>
      ),
      csv: campaignTitle,
      total: t("reportsCommon.total"),
      csvTotal: t("reportsCommon.total"),
    },
    { id: "creators", header: t("reportsBrand.colCreators"), numeric: true, cell: (row) => format.number(row.creators), csv: (row) => row.creators, total: format.number(totals.creators), csvTotal: totals.creators },
    {
      id: "posts",
      header: t("reportsBrand.colPostsApproved"),
      numeric: true,
      cell: (row) => t("reportsCommon.xOfY", { x: format.number(row.postsApproved), y: format.number(row.postsTotal) }),
      csv: (row) => `${row.postsApproved}/${row.postsTotal}`,
      total: t("reportsCommon.xOfY", { x: format.number(totals.postsApproved), y: format.number(totals.postsTotal) }),
      csvTotal: `${totals.postsApproved}/${totals.postsTotal}`,
    },
    { id: "views", header: t("reportsCommon.views"), numeric: true, hidden: !postStats, cell: (row) => count(row.views), csv: (row) => row.views, total: count(totals.views), csvTotal: totals.views },
    { id: "engagement", header: t("reportsCommon.engagement"), numeric: true, hidden: !postStats, cell: (row) => percent(row.engagement), csv: (row) => row.engagement, total: percent(totals.engagement), csvTotal: totals.engagement },
    { id: "spend", header: t("reportsBrand.colSpend"), numeric: true, cell: (row) => <Money amount={row.spend} />, csv: (row) => row.spend, total: <Money amount={totals.spend} />, csvTotal: totals.spend },
    {
      id: "cpm",
      header: t("reportsCommon.costPerThousand"),
      numeric: true,
      hidden: !postStats,
      cell: (row) => money(row.costPerThousandViews),
      csv: (row) => row.costPerThousandViews,
      total: money(totals.costPerThousandViews),
      csvTotal: totals.costPerThousandViews,
    },
  ];

  const creatorName = (row: BrandReportCreatorRow) => textOf(row.creator, "displayName", locale);
  const creatorColumns: ReportColumn<BrandReportCreatorRow>[] = [
    {
      id: "creator",
      header: t("reportsCommon.creator"),
      rowHeader: true,
      cell: (row) => (
        <span className="flex items-center gap-3">
          <InitialsAvatar name={creatorName(row)} size="sm" />
          {creatorName(row)}
        </span>
      ),
      csv: creatorName,
    },
    { id: "deals", header: t("reportsCommon.deals"), numeric: true, cell: (row) => format.number(row.deals), csv: (row) => row.deals },
    { id: "views", header: t("reportsCommon.views"), numeric: true, hidden: !postStats, cell: (row) => count(row.views), csv: (row) => row.views },
    { id: "engagement", header: t("reportsCommon.engagement"), numeric: true, hidden: !postStats, cell: (row) => percent(row.engagement), csv: (row) => row.engagement },
    { id: "paid", header: t("reportsBrand.colPaid"), numeric: true, cell: (row) => <Money amount={row.paid} />, csv: (row) => row.paid },
    {
      id: "onTime",
      header: t("reportsBrand.colOnTime"),
      numeric: true,
      cell: (row) => (row.delivered === 0 ? none : t("reportsCommon.xOfY", { x: format.number(row.onTime), y: format.number(row.delivered) })),
      csv: (row) => `${row.onTime}/${row.delivered}`,
    },
    { id: "revisions", header: t("reportsBrand.colRevisions"), numeric: true, cell: (row) => format.number(row.revisionsUsed), csv: (row) => row.revisionsUsed },
  ];

  const months = report.spendByMonth.map((point) => ({
    label: format.monthShort(point.month),
    value: point.amount,
    title: t("reportsCommon.reading", { label: format.monthLong(point.month), value: formatIqd(point.amount, locale) }),
    valueLabel: format.compact(point.amount),
  }));

  return (
    <>
      <div id="overview" className="flex scroll-mt-4 flex-col gap-6">
        <StatRow
          stats={[
            { label: t("reportsBrand.statSpend"), value: <Money amount={summary.spend} />, hint: t("reportsCommon.payments", { count: format.number(summary.paymentsConfirmed) }) },
            { label: t("reportsCommon.dealsCompleted"), value: format.number(summary.dealsCompleted), hint: t("reportsBrand.statOfStarted", { count: format.number(summary.dealsStarted) }) },
            // Views, cost per 1,000 views and engagement need a platform that posts are read from.
            ...(postStats
              ? [
                  { label: t("reportsBrand.statViews"), value: count(summary.views), hint: t("reportsBrand.statAcrossPosts", { count: format.number(summary.postsApproved) }) },
                  { label: t("reportsCommon.costPerThousand"), value: money(summary.costPerThousandViews), hint: t("reportsBrand.statCostHint") },
                  { label: t("reportsBrand.statEngagement"), value: percent(summary.avgEngagement), hint: t("reportsBrand.statEngagementHint") },
                ]
              : [{ label: t("reportsBrand.colPostsApproved"), value: format.number(summary.postsApproved) }]),
          ]}
        />
        <div className={cn("grid grid-cols-1 gap-4", postStats && "md:grid-cols-2")}>
          <ChartCard
            title={t("reportsBrand.spendByMonth")}
            subtitle={t("reportsBrand.spendByMonthHint")}
            numbers={summary.spend > 0 ? report.spendByMonth.map((point) => ({ label: format.monthYear(point.month), value: <Money amount={point.amount} /> })) : undefined}
          >
            <BarChart
              bars={months}
              ariaLabel={t("reportsCommon.chartLabel", { title: t("reportsBrand.spendByMonth"), readings: format.list(months.map((bar) => bar.title)) })}
              empty={<ChartEmpty>{t("reportsBrand.spendEmpty")}</ChartEmpty>}
            />
          </ChartCard>
          {postStats && (
            <ChartCard
              title={t("reportsBrand.viewsByCampaign")}
              subtitle={t("reportsBrand.viewsByCampaignHint")}
              note={running.length > 0 ? t("reportsBrand.stillRunning", { names: format.list(running) }) : undefined}
            >
              <ProgressRows
                ariaLabel={t("reportsBrand.viewsByCampaign")}
                rows={report.byCampaign.map((row) => ({ label: campaignTitle(row), value: row.views ?? 0, valueLabel: format.number(row.views ?? 0) }))}
                empty={<ChartEmpty>{t("reportsBrand.viewsEmpty")}</ChartEmpty>}
              />
            </ChartCard>
          )}
        </div>
      </div>
      <ReportTable
        id="by-campaign"
        title={t("reportsBrand.byCampaign")}
        columns={campaignColumns}
        rows={report.byCampaign}
        rowKey={(row) => row.campaignId}
        csvName="wasla-results-by-campaign"
        empty={null}
      />
      <ReportTable
        id="by-creator"
        title={t("reportsBrand.byCreator")}
        columns={creatorColumns}
        rows={report.byCreator}
        rowKey={(row) => row.creator.id}
        csvName="wasla-results-by-creator"
        empty={null}
        note={postStats ? t("reportsBrand.footnote") : undefined}
      />
    </>
  );
}
