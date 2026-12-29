"use client";

import type { Key, ReactNode } from "react";
import { DataTable } from "@/components/shared/DataTable";
import { WarningIcon } from "@/components/shared/icons";
import { Button } from "@/components/ui/button";
import { Card } from "@/components/ui/card";
import { useI18n, type I18nKey } from "@/i18n/I18nProvider";
import type { DataError, DeliverableType, Platform, PostUnavailable, ReportFilter, ReportPeriod, ReportRange } from "@/lib/data";
import { cn } from "@/lib/utils";
import { downloadCsv, type CsvCell } from "./csv";
import { useFormat } from "./format";

export const PLATFORM_LABEL: Record<Platform, I18nKey> = {
  instagram: "reportsCommon.platformInstagram",
  tiktok: "reportsCommon.platformTiktok",
  youtube: "reportsCommon.platformYoutube",
};

export const TYPE_LABEL: Record<DeliverableType, I18nKey> = {
  post: "reportsCommon.typePost",
  reel: "reportsCommon.typeReel",
  story: "reportsCommon.typeStory",
  video: "reportsCommon.typeVideo",
};

const UNAVAILABLE_LABEL: Record<PostUnavailable, I18nKey> = {
  no_account: "reportsCommon.reasonNoAccount",
  disconnected: "reportsCommon.reasonDisconnected",
  not_found: "reportsCommon.reasonNotFound",
};

type UnreadPost = { platform: Platform; unavailable: PostUnavailable | null };

/** Why a post has no numbers, in words; undefined when no reason is known. */
export function useUnavailableReason(): (post: UnreadPost) => string | undefined {
  const { t } = useI18n();
  return (post) => (post.unavailable ? t(UNAVAILABLE_LABEL[post.unavailable], { platform: t(PLATFORM_LABEL[post.platform]) }) : undefined);
}

/** "Not available" for a post without numbers, with the reason under it when one is known. */
export function NotAvailable({ post }: { post: UnreadPost }) {
  const { t } = useI18n();
  const reason = useUnavailableReason()(post);
  return (
    <Muted>
      {t("reportsCommon.notAvailable")}
      {reason && <span className="block min-w-44 text-sm font-normal whitespace-normal">{reason}</span>}
    </Muted>
  );
}

/** A custom range covers at most 24 months: the day that many months from `iso`, less (or plus) one day. */
function monthsAway(iso: string | undefined, months: number): string | undefined {
  if (!iso) return undefined;
  const [year, month, day] = iso.split("-").map(Number);
  const date = new Date(Date.UTC(year, month - 1 + months, day - Math.sign(months)));
  return date.toISOString().slice(0, 10);
}

const PERIODS: ReportPeriod[] = ["last_6_months", "this_month", "this_year", "custom"];
const PERIOD_LABEL: Record<ReportPeriod, I18nKey> = {
  last_6_months: "reportsCommon.periodLast6Months",
  this_month: "reportsCommon.periodThisMonth",
  this_year: "reportsCommon.periodThisYear",
  custom: "reportsCommon.periodCustom",
};

/** Hides everything but the report when printing ("Export PDF"), and lets wide tables print in full. */
export function ReportPrintStyles() {
  return (
    <style>{`@media print {
  body > :not(main) { display: none !important; }
  main .btn, main .report-no-print, main dialog { display: none !important; }
  main .overflow-x-auto { overflow: visible !important; }
  main .stats { display: grid !important; grid-template-columns: repeat(3, minmax(0, 1fr)); }
  main section, main table, main .card { break-inside: avoid; }
}`}</style>
  );
}

export function ReportLoading() {
  const { t } = useI18n();
  return (
    <div role="status" aria-label={t("common.loading")} className="flex flex-col gap-6">
      <div className="h-28 w-full skeleton" />
      <div className="grid gap-4 md:grid-cols-2">
        <div className="h-64 skeleton" />
        <div className="h-64 skeleton" />
      </div>
      <div className="h-48 w-full skeleton" />
    </div>
  );
}

export function ReportError({ error, action }: { error: DataError; action?: ReactNode }) {
  const { tError } = useI18n();
  return (
    <div role="alert" className="alert alert-error alert-soft">
      <WarningIcon className="flex-none" />
      <span>{tError(error.code)}</span>
      {action}
    </div>
  );
}

/** "Oct 2026 to Mar 2027" */
export function RangeText({ range, className }: { range: ReportRange; className?: string }) {
  const { t } = useI18n();
  const format = useFormat();
  const from = format.monthYear(range.from);
  const to = format.monthYear(range.to);
  return (
    <span className={cn("text-sm text-base-content/70", className)}>{from === to ? from : t("reportsCommon.range", { from, to })}</span>
  );
}

/** The card of filters above a report: period (with dates for a custom range), the page's own selects, the range and Export PDF. */
export function ReportFilterBar({
  filter,
  onChange,
  range,
  children,
}: {
  filter: ReportFilter;
  onChange: (next: ReportFilter) => void;
  range?: ReportRange;
  /** Extra selects (campaign, platform, city). */
  children?: ReactNode;
}) {
  const { t } = useI18n();
  const period = filter.period ?? "last_6_months";
  return (
    <Card className="report-no-print flex-row flex-wrap items-center gap-3 p-4">
      <label className="flex items-center gap-2 text-sm">
        {t("reportsCommon.period")}
        <select
          className="select h-11 w-auto"
          value={period}
          onChange={(event) => {
            const next = event.target.value as ReportPeriod;
            onChange({ ...filter, period: next, from: next === "custom" ? range?.from : undefined, to: next === "custom" ? range?.to : undefined });
          }}
        >
          {PERIODS.map((value) => (
            <option key={value} value={value}>
              {t(PERIOD_LABEL[value])}
            </option>
          ))}
        </select>
      </label>
      {period === "custom" && (
        <>
          <label className="flex items-center gap-2 text-sm">
            {t("reportsCommon.from")}
            <input
              type="date"
              className="input h-11 w-auto"
              value={filter.from ?? ""}
              min={monthsAway(filter.to, -24)}
              max={filter.to}
              onChange={(event) => onChange({ ...filter, from: event.target.value || undefined })}
            />
          </label>
          <label className="flex items-center gap-2 text-sm">
            {t("reportsCommon.to")}
            <input
              type="date"
              className="input h-11 w-auto"
              value={filter.to ?? ""}
              min={filter.from}
              max={monthsAway(filter.from, 24)}
              onChange={(event) => onChange({ ...filter, to: event.target.value || undefined })}
            />
          </label>
        </>
      )}
      {children}
      <div className="ms-auto flex flex-wrap items-center gap-3">
        {range && <RangeText range={range} />}
        <Button variant="outline" size="sm" onClick={() => window.print()}>
          {t("reportsCommon.exportPdf")}
        </Button>
      </div>
    </Card>
  );
}

/** A select in the filter bar: "All ..." first, then the options. */
export function FilterSelect({
  label,
  allLabel,
  value,
  options,
  onChange,
}: {
  label: string;
  allLabel: string;
  value: string | undefined;
  options: { value: string; label: string }[];
  onChange: (value: string | undefined) => void;
}) {
  return (
    <select className="select h-11 w-auto max-w-full" aria-label={label} value={value ?? ""} onChange={(event) => onChange(event.target.value || undefined)}>
      <option value="">{allLabel}</option>
      {options.map((option) => (
        <option key={option.value} value={option.value}>
          {option.label}
        </option>
      ))}
    </select>
  );
}

export function PlatformSelect({ value, onChange, platforms }: { value: Platform | undefined; onChange: (value: Platform | undefined) => void; platforms?: Platform[] }) {
  const { t } = useI18n();
  return (
    <FilterSelect
      label={t("reportsCommon.platform")}
      allLabel={t("reportsCommon.allPlatforms")}
      value={value}
      options={(platforms ?? (["instagram", "tiktok", "youtube"] as Platform[])).map((platform) => ({ value: platform, label: t(PLATFORM_LABEL[platform]) }))}
      onChange={(next) => onChange(next as Platform | undefined)}
    />
  );
}

/** A chart on a card: title, what is measured, the chart, and the same numbers as a table on request. */
export function ChartCard({
  title,
  subtitle,
  badge,
  numbers,
  note,
  children,
}: {
  title: string;
  subtitle?: string;
  badge?: ReactNode;
  /** The chart's numbers, for the "Show as a table" disclosure: label and value per row. */
  numbers?: { label: string; value: ReactNode }[];
  note?: ReactNode;
  children: ReactNode;
}) {
  const { t } = useI18n();
  return (
    <Card className="min-w-0 gap-3.5">
      <div className="flex flex-wrap items-start justify-between gap-2">
        <div>
          <h2 className="text-lg font-semibold">{title}</h2>
          {subtitle && <p className="text-sm text-base-content/70">{subtitle}</p>}
        </div>
        {badge}
      </div>
      {children}
      {note && <p className="text-sm text-base-content/70">{note}</p>}
      {numbers && numbers.length > 0 && (
        <details className="text-sm">
          <summary className="inline-flex min-h-11 cursor-pointer items-center text-base-content/70">{t("reportsCommon.showTable")}</summary>
          <table className="table table-sm">
            <caption className="sr-only">{title}</caption>
            <tbody>
              {numbers.map((row, i) => (
                <tr key={i}>
                  <th scope="row" className="font-normal">
                    {row.label}
                  </th>
                  <td className="text-end whitespace-nowrap tabular-nums">{row.value}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </details>
      )}
    </Card>
  );
}

/** What a chart card shows when the period has nothing to draw. */
export function ChartEmpty({ children }: { children: ReactNode }) {
  return (
    <p className="flex min-h-32 items-center justify-center rounded-box border border-dashed border-base-300 px-4 py-6 text-center text-sm text-base-content/70">
      {children}
    </p>
  );
}

export interface ReportColumn<Row> {
  id: string;
  header: string;
  cell: (row: Row) => ReactNode;
  /** The raw value for the CSV file; leave out to keep the column out of the file. */
  csv?: (row: Row) => CsvCell;
  /** The cell of the totals row. */
  total?: ReactNode;
  csvTotal?: CsvCell;
  numeric?: boolean;
  rowHeader?: boolean;
  className?: string;
  /** Left out of the table, its totals row and the CSV file. */
  hidden?: boolean;
}

/**
 * A report table with its heading and an "Export CSV" button: the shared `DataTable`, with the
 * columns' totals as its footer row.
 */
export function ReportTable<Row>({
  id,
  title,
  columns,
  rows,
  rowKey,
  csvName,
  empty,
  note,
}: {
  id?: string;
  title: string;
  columns: ReportColumn<Row>[];
  rows: Row[];
  rowKey: (row: Row) => Key;
  /** File name without the extension. */
  csvName: string;
  empty: ReactNode;
  note?: ReactNode;
}) {
  const { t } = useI18n();
  const shown = columns.filter((column) => !column.hidden);
  const hasTotals = shown.some((column) => column.total !== undefined);
  const exportCsv = () => {
    const exported = shown.filter((column) => column.csv);
    const lines: CsvCell[][] = [exported.map((column) => column.header), ...rows.map((row) => exported.map((column) => column.csv!(row)))];
    if (hasTotals) lines.push(exported.map((column) => column.csvTotal));
    downloadCsv(csvName, lines);
  };

  return (
    <section id={id} className="flex min-w-0 scroll-mt-4 flex-col gap-3">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <h2 className="text-xl font-semibold">{title}</h2>
        {rows.length > 0 && (
          <Button variant="outline" size="sm" onClick={exportCsv}>
            {t("reportsCommon.exportCsv")}
          </Button>
        )}
      </div>
      {rows.length === 0 ? (
        empty
      ) : (
        <DataTable columns={shown.map((column) => ({ ...column, footer: column.total }))} rows={rows} rowKey={rowKey} caption={title} />
      )}
      {note && <p className="text-sm text-base-content/70">{note}</p>}
    </section>
  );
}

/** A muted "None" / "Not available" in a table cell. */
export function Muted({ children }: { children: ReactNode }) {
  return <span className="text-base-content/70">{children}</span>;
}
