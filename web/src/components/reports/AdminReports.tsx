"use client";

import { useState } from "react";
import { PageContainer } from "@/components/layout/PageContainer";
import { PageHeader } from "@/components/layout/PageHeader";
import { StatRow } from "@/components/layout/StatRow";
import { Money } from "@/components/shared/Money";
import { useI18n, type I18nKey } from "@/i18n/I18nProvider";
import { getDataSource, type AdminReport, type DocumentKind, type ReferenceLists, type ReportFilter } from "@/lib/data";
import { useData } from "@/lib/data/hooks";
import { useCreatorStats } from "@/lib/data/platforms";
import { cn } from "@/lib/utils";
import { BarChart } from "./charts/BarChart";
import { ProgressRows } from "./charts/ProgressRows";
import { useFormat } from "./format";
import {
  ChartCard,
  ChartEmpty,
  FilterSelect,
  Muted,
  PLATFORM_LABEL,
  ReportError,
  ReportFilterBar,
  ReportLoading,
  ReportPrintStyles,
  ReportTable,
  type ReportColumn,
} from "./reportBits";

const DOCUMENT_LABEL: Record<DocumentKind, I18nKey> = {
  TRADE_LICENCE: "reportsAdmin.docTradeLicence",
  NATIONAL_ID: "reportsAdmin.docNationalId",
};

type ReviewRow = AdminReport["reviews"][number];
type ConnectionRow = AdminReport["platformConnections"][number];
type NicheRow = AdminReport["byNiche"][number];

/** Platform reports for admins (/admin/reports): how the pilot is doing against its targets. */
export function AdminReports() {
  const { t, locale } = useI18n();
  const ds = getDataSource();
  const [filter, setFilter] = useState<ReportFilter>({});
  const report = useData("reports-admin", () => ds.reports.admin(filter), [JSON.stringify(filter)]);
  const lists = useData("reports-admin-lists", () => ds.reference.lists());

  return (
    <PageContainer>
      <ReportPrintStyles />
      <PageHeader title={t("pages.adminReports")} description={t("reportsAdmin.description")} />
      <ReportFilterBar filter={filter} onChange={setFilter} range={report.data?.range}>
        <FilterSelect
          label={t("reportsAdmin.city")}
          allLabel={t("reportsAdmin.allCities")}
          value={filter.cityId}
          options={(lists.data?.cities ?? []).map((city) => ({ value: city.id, label: city.label[locale] }))}
          onChange={(cityId) => setFilter({ ...filter, cityId })}
        />
      </ReportFilterBar>
      {report.error && report.data && <ReportError error={report.error} />}
      {report.error && !report.data ? (
        <ReportError error={report.error} />
      ) : !report.data ? (
        <ReportLoading />
      ) : (
        <AdminReportBody report={report.data} lists={lists.data} />
      )}
    </PageContainer>
  );
}

function AdminReportBody({ report, lists }: { report: AdminReport; lists: ReferenceLists | undefined }) {
  const { t, locale } = useI18n();
  // Verified creators and platform connections exist only when a platform can be connected.
  const hasCreatorStats = useCreatorStats().on;
  const format = useFormat();
  const { summary, funnel } = report;

  const months = report.newAccountsByMonth.map((point) => ({
    label: format.monthShort(point.month),
    value: point.count,
    title: t("reportsAdmin.accountsReading", { month: format.monthLong(point.month), count: format.number(point.count) }),
    valueLabel: format.number(point.count),
  }));
  const anyAccounts = months.some((bar) => bar.value > 0);

  const count = <Row,>(id: string, header: string, value: (row: Row) => number): ReportColumn<Row> => ({
    id,
    header,
    numeric: true,
    cell: (row) => format.number(value(row)),
    csv: value,
  });

  const reviewColumns: ReportColumn<ReviewRow>[] = [
    { id: "document", header: t("reportsAdmin.colDocument"), rowHeader: true, cell: (row) => t(DOCUMENT_LABEL[row.kind]), csv: (row) => t(DOCUMENT_LABEL[row.kind]) },
    count("waiting", t("reportsAdmin.colWaiting"), (row) => row.waiting),
    count("approved", t("reportsAdmin.colApproved"), (row) => row.approved),
    count("rejected", t("reportsAdmin.colRejected"), (row) => row.rejected),
  ];
  const connectionColumns: ReportColumn<ConnectionRow>[] = [
    { id: "platform", header: t("reportsCommon.platform"), rowHeader: true, cell: (row) => t(PLATFORM_LABEL[row.platform]), csv: (row) => t(PLATFORM_LABEL[row.platform]) },
    count("connected", t("reportsAdmin.colConnected"), (row) => row.connected),
    count("stale", t("reportsAdmin.colStale"), (row) => row.stale),
    count("failures", t("reportsAdmin.colSyncFailures"), (row) => row.syncFailuresToday),
  ];
  const nicheName = (row: NicheRow) => lists?.niches.find((niche) => niche.id === row.nicheId)?.label[locale] ?? row.nicheId;
  const nicheColumns: ReportColumn<NicheRow>[] = [
    { id: "niche", header: t("reportsAdmin.colNiche"), rowHeader: true, cell: nicheName, csv: nicheName },
    count("campaigns", t("reportsAdmin.colCampaigns"), (row) => row.campaigns),
    count("applications", t("reportsCommon.applications"), (row) => row.applications),
    count("deals", t("reportsCommon.deals"), (row) => row.deals),
    {
      id: "average",
      header: t("reportsAdmin.colAverageDeal"),
      numeric: true,
      cell: (row) => (row.averageDeal === null ? <Muted>{t("reportsCommon.none")}</Muted> : <Money amount={row.averageDeal} />),
      csv: (row) => row.averageDeal,
    },
    count("disputes", t("reportsAdmin.colDisputes"), (row) => row.disputes),
  ];

  return (
    <>
      <StatRow
        stats={[
          {
            label: t("reportsAdmin.statSigned"),
            value: t("reportsCommon.xOfY", { x: format.number(summary.signedContracts), y: format.number(summary.pilotGate) }),
            hint: t("reportsAdmin.statPilotGate"),
          },
          { label: t("reportsAdmin.statActiveBrands"), value: format.number(summary.activeBrands), hint: t("reportsAdmin.statOfSignedUp", { count: format.number(summary.brands) }) },
          // A creator is verified through a connected platform account (THE-24); until then, the creators who signed up.
          hasCreatorStats && summary.verifiedCreators !== null
            ? { label: t("reportsAdmin.statVerifiedCreators"), value: format.number(summary.verifiedCreators), hint: t("reportsAdmin.statOfSignedUp", { count: format.number(summary.creators) }) }
            : { label: t("reportsAdmin.statCreators"), value: format.number(summary.creators), hint: t("reportsAdmin.statSignedUp") },
          { label: t("reportsAdmin.statPayments"), value: <Money amount={summary.paymentsTracked} />, hint: t("reportsAdmin.statPaymentsHint") },
          { label: t("reportsAdmin.statPaidLate"), value: format.percent(summary.paidLatePercent), hint: t("reportsAdmin.statPaidLateHint") },
        ]}
      />
      <div className="grid grid-cols-1 gap-4 md:grid-cols-2">
        <ChartCard
          title={t("reportsAdmin.newAccounts")}
          subtitle={t("reportsAdmin.newAccountsHint")}
          numbers={anyAccounts ? report.newAccountsByMonth.map((point) => ({ label: format.monthYear(point.month), value: format.number(point.count) })) : undefined}
        >
          <BarChart
            bars={months}
            ariaLabel={t("reportsCommon.chartLabel", { title: t("reportsAdmin.newAccounts"), readings: format.list(months.map((bar) => bar.title)) })}
            empty={<ChartEmpty>{t("reportsAdmin.newAccountsEmpty")}</ChartEmpty>}
          />
        </ChartCard>
        <ChartCard title={t("reportsAdmin.funnel")} subtitle={t("reportsAdmin.funnelHint")}>
          <ProgressRows
            ariaLabel={t("reportsAdmin.funnel")}
            rows={[
              { label: t("reportsAdmin.funnelPublished"), value: funnel.campaignsPublished, valueLabel: format.number(funnel.campaignsPublished) },
              { label: t("reportsCommon.applications"), value: funnel.applications, valueLabel: format.number(funnel.applications) },
              { label: t("reportsAdmin.funnelStarted"), value: funnel.dealsStarted, valueLabel: format.number(funnel.dealsStarted) },
              { label: t("reportsAdmin.funnelSigned"), value: funnel.termsSigned, valueLabel: format.number(funnel.termsSigned) },
              { label: t("reportsCommon.dealsCompleted"), value: funnel.dealsCompleted, valueLabel: format.number(funnel.dealsCompleted) },
            ]}
            empty={<ChartEmpty>{t("reportsAdmin.funnelEmpty")}</ChartEmpty>}
          />
        </ChartCard>
      </div>
      <div className={cn("grid grid-cols-1 gap-6", hasCreatorStats && "md:grid-cols-2")}>
        <ReportTable
          title={t("reportsAdmin.reviews")}
          columns={reviewColumns}
          rows={report.reviews}
          rowKey={(row) => row.kind}
          csvName="wasla-sign-up-reviews"
          empty={null}
          note={report.medianReviewHours === null ? t("reportsAdmin.medianNone") : t("reportsAdmin.median", { hours: format.number(report.medianReviewHours) })}
        />
        {hasCreatorStats && (
          <ReportTable
            title={t("reportsAdmin.connections")}
            columns={connectionColumns}
            rows={report.platformConnections}
            rowKey={(row) => row.platform}
            csvName="wasla-platform-connections"
            empty={null}
          />
        )}
      </div>
      <ReportTable
        title={t("reportsAdmin.byNiche")}
        columns={nicheColumns}
        rows={report.byNiche}
        rowKey={(row) => row.nicheId}
        csvName="wasla-campaigns-by-niche"
        empty={<ChartEmpty>{t("reportsAdmin.byNicheEmpty")}</ChartEmpty>}
      />
    </>
  );
}
