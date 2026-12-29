"use client";

import Link from "next/link";
import { PageContainer } from "@/components/layout/PageContainer";
import { PageHeader } from "@/components/layout/PageHeader";
import { StatRow } from "@/components/layout/StatRow";
import { Money } from "@/components/shared/Money";
import { StatusBadge } from "@/components/shared/StatusBadge";
import { Button } from "@/components/ui/button";
import { useI18n } from "@/i18n/I18nProvider";
import { getDataSource, textOf, type CampaignReport as CampaignReportData, type CampaignReportPostRow } from "@/lib/data";
import { useData } from "@/lib/data/hooks";
import { showsPostNumbers, useCreatorStats } from "@/lib/data/platforms";
import { baghdadToday } from "@/lib/format";
import { routes } from "@/lib/routes";
import { cn } from "@/lib/utils";
import { BarChart } from "./charts/BarChart";
import { ProgressRows } from "./charts/ProgressRows";
import { useFormat } from "./format";
import { ChartCard, ChartEmpty, Muted, NotAvailable, PLATFORM_LABEL, ReportError, ReportLoading, ReportPrintStyles, ReportTable, TYPE_LABEL, useUnavailableReason, type ReportColumn } from "./reportBits";

type PaymentRow = CampaignReportData["payments"][number];

/** One campaign's report for its brand (/reports/campaigns/[id]). */
export function CampaignReport({ campaignId }: { campaignId: string }) {
  const { t, locale } = useI18n();
  const ds = getDataSource();
  const report = useData(`reports-campaign:${campaignId}`, () => ds.reports.campaign(campaignId), [campaignId]);
  const back = { label: t("pages.brandReports"), href: routes.reports(locale) };

  if (!report.data) {
    return (
      <PageContainer>
        <PageHeader title={t("pages.campaignReport")} breadcrumbs={[back, { label: t("pages.campaignReport") }]} />
        {report.error ? (
          <ReportError
            error={report.error}
            action={
              <Link href={back.href} className="btn min-h-11 btn-outline btn-sm">
                {t("reportsCampaign.backToReports")}
              </Link>
            }
          />
        ) : (
          <ReportLoading />
        )}
      </PageContainer>
    );
  }
  return <CampaignReportBody report={report.data} />;
}

function CampaignReportBody({ report }: { report: CampaignReportData }) {
  const { t, locale } = useI18n();
  // The funnel's "with a connected account" line needs a platform that can be connected, and a
  // post's numbers one that its own platform can.
  const stats = useCreatorStats();
  const accountStats = stats.on;
  const format = useFormat();
  const { campaign, summary, funnel } = report;
  const postStats = showsPostNumbers(stats, [...campaign.platforms, ...report.posts.map((post) => post.platform)]);
  const reasonOf = useUnavailableReason();
  const title = textOf(campaign, "title", locale);
  const none = <Muted>{t("reportsCommon.none")}</Muted>;
  const facts = [
    format.list(campaign.platforms.map((platform) => t(PLATFORM_LABEL[platform]))),
    t("reportsCampaign.creators", { count: format.number(report.creators) }),
    report.ranFrom && report.ranTo ? t("reportsCampaign.ran", { from: format.day(report.ranFrom), to: format.day(report.ranTo) }) : null,
  ].filter(Boolean);

  const days = report.viewsByDay.map((views, i) => ({
    label: i === 0 ? t("reportsCampaign.dayFirst", { day: format.number(1) }) : format.number(i + 1),
    value: views,
    title: t("reportsCampaign.dayReading", { day: format.number(i + 1), views: format.number(views) }),
    valueLabel: format.compact(views),
  }));

  const creatorName = (row: { creator: CampaignReportPostRow["creator"] }) => textOf(row.creator, "displayName", locale);
  const postColumns: ReportColumn<CampaignReportPostRow>[] = [
    { id: "creator", header: t("reportsCommon.creator"), rowHeader: true, className: "whitespace-nowrap", cell: creatorName, csv: creatorName },
    {
      id: "deliverable",
      header: t("reportsCampaign.colDeliverable"),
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
    { id: "posted", header: t("reportsCommon.posted"), numeric: true, cell: (row) => (row.postedAt ? format.day(row.postedAt) : none), csv: (row) => (row.postedAt ? baghdadToday(new Date(row.postedAt)) : undefined) },
    {
      id: "views",
      header: t("reportsCommon.views"),
      numeric: true,
      hidden: !postStats,
      cell: (row) => (row.views === null ? <NotAvailable post={row} /> : format.number(row.views)),
      csv: (row) => row.views ?? reasonOf(row),
    },
    {
      id: "likes",
      header: t("reportsCampaign.colLikes"),
      numeric: true,
      hidden: !postStats,
      cell: (row) =>
        row.likes !== null ? (
          format.number(row.likes)
        ) : (
          <Muted>{row.views === null ? t("reportsCommon.notAvailable") : t("reportsCampaign.notSharedBy", { platform: t(PLATFORM_LABEL[row.platform]) })}</Muted>
        ),
      csv: (row) => row.likes,
    },
    {
      id: "comments",
      header: t("reportsCampaign.colComments"),
      numeric: true,
      hidden: !postStats,
      cell: (row) =>
        row.comments !== null ? (
          format.number(row.comments)
        ) : (
          <Muted>{row.views === null ? t("reportsCommon.notAvailable") : t("reportsCampaign.notShared")}</Muted>
        ),
      csv: (row) => row.comments,
    },
    { id: "engagement", header: t("reportsCommon.engagement"), numeric: true, hidden: !postStats, cell: (row) => (row.engagement === null ? none : format.percent(row.engagement)), csv: (row) => row.engagement },
    {
      id: "post",
      header: t("reportsCampaign.colPost"),
      cell: (row) =>
        row.postUrl ? (
          <a
            href={row.postUrl}
            target="_blank"
            rel="noopener noreferrer"
            className="inline-flex min-h-9 items-center link link-primary"
            aria-label={t("reportsCampaign.openPostOf", { creator: creatorName(row), title: row.title })}
          >
            {t("reportsCampaign.openPost")}
          </a>
        ) : (
          none
        ),
      csv: (row) => row.postUrl,
    },
  ];

  const paymentColumns: ReportColumn<PaymentRow>[] = [
    { id: "creator", header: t("reportsCommon.creator"), rowHeader: true, className: "whitespace-nowrap", cell: creatorName, csv: creatorName },
    { id: "agreed", header: t("reportsCommon.agreed"), numeric: true, cell: (row) => <Money amount={row.agreed} />, csv: (row) => row.agreed },
    { id: "confirmed", header: t("reportsCommon.paidAndConfirmed"), numeric: true, cell: (row) => <Money amount={row.confirmed} />, csv: (row) => row.confirmed },
    {
      id: "onTime",
      header: t("reportsCommon.paidOnTime"),
      numeric: true,
      cell: (row) => t("reportsCampaign.paymentsOnTime", { x: format.number(row.paidOnTime), y: format.number(row.paymentsTotal) }),
      csv: (row) => `${row.paidOnTime}/${row.paymentsTotal}`,
    },
  ];

  return (
    <PageContainer>
      <ReportPrintStyles />
      <PageHeader
        breadcrumbs={[{ label: t("pages.brandReports"), href: routes.reports(locale) }, { label: title }]}
        title={
          <span className="flex flex-wrap items-center gap-3">
            {title}
            <StatusBadge kind="campaign" state={campaign.state} />
          </span>
        }
        description={facts.join(" · ")}
        actions={
          <Button variant="outline" size="sm" onClick={() => window.print()}>
            {t("reportsCommon.exportPdf")}
          </Button>
        }
      />
      <StatRow
        stats={[
          { label: t("reportsCampaign.statSpend"), value: <Money amount={summary.spend} />, hint: <>{t("reportsCampaign.statOfAgreed")} <Money amount={summary.agreed} /></> },
          // Views, likes and comments and cost per 1,000 views need a platform that posts are read from.
          ...(postStats
            ? [
                { label: t("reportsCommon.views"), value: summary.views === null ? none : format.number(summary.views), hint: t("reportsCampaign.statPosts", { count: format.number(summary.posts) }) },
                {
                  label: t("reportsCampaign.statInteractions"),
                  value: summary.likesAndComments === null ? none : format.number(summary.likesAndComments),
                  hint: summary.engagement === null ? t("reportsCampaign.statNoEngagement") : t("reportsCampaign.statEngagement", { percent: format.percent(summary.engagement) }),
                },
                {
                  label: t("reportsCommon.costPerThousand"),
                  value: summary.costPerThousandViews === null ? none : <Money amount={summary.costPerThousandViews} />,
                  hint:
                    summary.brandAvgCostPerThousandViews === null ? undefined : (
                      <>{t("reportsCampaign.statYourAverage")} <Money amount={summary.brandAvgCostPerThousandViews} /></>
                    ),
                },
              ]
            : [{ label: t("reportsCampaign.funnelApproved"), value: format.number(summary.posts) }]),
        ]}
      />
      <div className={cn("grid grid-cols-1 gap-4", postStats && "md:grid-cols-2")}>
        {postStats && (
          <ChartCard
            title={t("reportsCampaign.viewsPerDay")}
            subtitle={t("reportsCampaign.viewsPerDayHint", { count: format.number(summary.posts) })}
            numbers={(summary.views ?? 0) > 0 ? days.map((day, i) => ({ label: t("reportsCampaign.dayFirst", { day: format.number(i + 1) }), value: format.number(day.value) })) : undefined}
          >
            <BarChart
              bars={days}
              ariaLabel={t("reportsCommon.chartLabel", { title: t("reportsCampaign.viewsPerDay"), readings: format.list(days.map((day) => day.title)) })}
              empty={<ChartEmpty>{t("reportsCampaign.viewsEmpty")}</ChartEmpty>}
            />
          </ChartCard>
        )}
        <ChartCard
          title={t("reportsCampaign.funnel")}
          subtitle={t("reportsCampaign.funnelHint")}
          note={
            accountStats && funnel.applications > 0 && funnel.withConnectedAccount !== null
              ? t("reportsCampaign.funnelConnected", { x: format.number(funnel.withConnectedAccount), y: format.number(funnel.applications) })
              : undefined
          }
        >
          <ProgressRows
            ariaLabel={t("reportsCampaign.funnel")}
            rows={[
              { label: t("reportsCommon.applications"), value: funnel.applications, valueLabel: format.number(funnel.applications) },
              { label: t("reportsCampaign.funnelShortlisted"), value: funnel.shortlisted, valueLabel: format.number(funnel.shortlisted) },
              { label: t("reportsCampaign.funnelSigned"), value: funnel.dealsSigned, valueLabel: format.number(funnel.dealsSigned) },
              { label: t("reportsCampaign.funnelApproved"), value: funnel.postsApproved, valueLabel: format.number(funnel.postsApproved) },
            ]}
            empty={<ChartEmpty>{t("reportsCampaign.funnelEmpty")}</ChartEmpty>}
          />
        </ChartCard>
      </div>
      <ReportTable
        title={t("reportsCampaign.posts")}
        columns={postColumns}
        rows={report.posts}
        rowKey={(row) => row.deliverableId}
        csvName="wasla-campaign-posts"
        empty={<ChartEmpty>{t("reportsCampaign.postsEmpty")}</ChartEmpty>}
        note={postStats && report.posts.length > 0 && report.metricsReadAt ? t("reportsCampaign.postsFootnote", { when: format.dayTime(report.metricsReadAt) }) : undefined}
      />
      <ReportTable
        title={t("reportsCampaign.payments")}
        columns={paymentColumns}
        rows={report.payments}
        rowKey={(row) => row.creator.id}
        csvName="wasla-campaign-payments"
        empty={<ChartEmpty>{t("reportsCampaign.paymentsEmpty")}</ChartEmpty>}
      />
    </PageContainer>
  );
}
