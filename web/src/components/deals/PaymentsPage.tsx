"use client";

import Link from "next/link";
import { useState } from "react";
import { EmptyState } from "@/components/layout/EmptyState";
import { PageContainer } from "@/components/layout/PageContainer";
import { PageHeader } from "@/components/layout/PageHeader";
import { StatRow } from "@/components/layout/StatRow";
import { DataTable, type Column } from "@/components/shared/DataTable";
import { CashIcon } from "@/components/shared/icons";
import { Money } from "@/components/shared/Money";
import { StatusBadge } from "@/components/shared/StatusBadge";
import { Button } from "@/components/ui/button";
import { useI18n } from "@/i18n/I18nProvider";
import { useAuth } from "@/lib/auth/AuthProvider";
import { getDataSource, textOf, type PaymentRow, type PaymentState } from "@/lib/data";
import { useAction, useData } from "@/lib/data/hooks";
import { routes } from "@/lib/routes";
import { cn } from "@/lib/utils";
import { partyNames, useDealFormat } from "./format";
import { Dialog, ErrorNote, useToast } from "./parts";
import { MarkPaidForm } from "./PaymentCard";

type Tab = "all" | PaymentState;
const TABS: Tab[] = ["all", "pending", "marked_paid", "confirmed", "overdue"];

/** Every payment across the viewer's deals (/payments). */
export function PaymentsPage() {
  const { t, locale } = useI18n();
  const { user } = useAuth();
  const ds = getDataSource();
  const format = useDealFormat();
  const { toast, show } = useToast();
  const [tab, setTab] = useState<Tab>("all");
  const { data, loading, error, reload } = useData("payments", () => ds.payments.list(tab === "all" ? undefined : tab), [tab]);
  const [paying, setPaying] = useState<PaymentRow | null>(null);
  const confirm = useAction((paymentId: string) => ds.payments.confirm(paymentId));
  const isCreator = user?.role === "CREATOR";

  const otherName = (row: PaymentRow) => {
    const names = partyNames(row, locale);
    return isCreator ? names.brand : names.creator;
  };
  const isLive = (row: PaymentRow) => row.deal.state === "active" || row.deal.state === "in_review";
  const muted = (text: string) => <span className="text-sm text-base-content/70">{text}</span>;
  const countText = (n: number) => (n === 1 ? t("dealsPayments.countOne") : t("dealsPayments.countMany", { count: format.count(n) }));

  const action = (row: PaymentRow) => {
    const { payment } = row;
    if (payment.state === "confirmed") {
      return payment.reference ? (
        <span className="text-sm text-base-content/70">
          {t("dealsWork.reference")} <bdi>{payment.reference}</bdi>
        </span>
      ) : null;
    }
    if (!isLive(row)) return muted(row.deal.state === "disputed" ? t("dealsPayments.pausedDispute") : t("dealsPayments.dealClosed"));
    if (isCreator) {
      if (payment.state !== "marked_paid") return muted(t("dealsWork.waitingToPay", { name: otherName(row) }));
      return (
        <Button
          size="sm"
          className="whitespace-nowrap"
          disabled={confirm.pending}
          onClick={async () => {
            if (await confirm.run(payment.id)) {
              show(t("dealsWork.confirmedToast"));
              await reload();
            }
          }}
        >
          {t("dealsWork.confirmReceipt")}
        </Button>
      );
    }
    if (payment.state === "marked_paid") return muted(t("dealsWork.waitingToConfirm", { name: otherName(row) }));
    return (
      <Button size="sm" className="whitespace-nowrap" variant={payment.state === "overdue" ? "default" : "outline"} onClick={() => setPaying(row)}>
        {t("dealsWork.markAsPaid")}
      </Button>
    );
  };

  const columns: Column<PaymentRow>[] = [
    {
      id: "party",
      header: isCreator ? t("dealsList.colBrand") : t("dealsList.colCreator"),
      rowHeader: true,
      className: "font-medium",
      cell: otherName,
    },
    {
      id: "deal",
      header: t("dealsPayments.colDeal"),
      cell: (row) => (
        <>
          <Link href={routes.dealWork(locale, row.deal.id)} className="link inline-flex min-h-9 items-center link-primary">
            {textOf(row.campaign, "title", locale)}
          </Link>
          <span className="block text-sm text-base-content/70">
            {t("dealsWork.paymentOf", { n: format.count(row.payment.sequence), total: format.count(row.of) })}
          </span>
        </>
      ),
    },
    { id: "amount", header: t("dealsPayments.colAmount"), numeric: true, cell: (row) => <Money amount={row.payment.amount} /> },
    {
      id: "due",
      header: t("dealsPayments.colDue"),
      className: "whitespace-nowrap",
      cell: (row) => (
        <>
          {format.day(row.payment.dueDate)}
          {row.payment.state === "overdue" && <span className="block text-sm text-error">{format.relative(row.payment.dueDate)}</span>}
        </>
      ),
    },
    { id: "state", header: t("dealsPayments.colState"), cell: (row) => <StatusBadge kind="payment" state={row.payment.state} /> },
    { id: "action", header: <span className="sr-only">{t("dealsPayments.colAction")}</span>, cell: action },
  ];

  const exportCsv = () => {
    if (!data) return;
    const header = [
      isCreator ? t("dealsList.colBrand") : t("dealsList.colCreator"),
      t("dealsPayments.colDeal"),
      t("dealsPayments.csvPayment"),
      t("dealsPayments.csvAmount"),
      t("dealsPayments.colDue"),
      t("dealsPayments.colState"),
      t("dealsPayments.csvReference"),
    ];
    const lines = data.rows.map((row) => [
      otherName(row),
      textOf(row.campaign, "title", locale),
      `${row.payment.sequence}/${row.of}`,
      String(row.payment.amount),
      row.payment.dueDate,
      t(`status.payment_${row.payment.state}`),
      row.payment.reference ?? "",
    ]);
    const cell = (value: string) => `"${value.replace(/"/g, '""')}"`;
    // The byte-order mark makes spreadsheet apps read Arabic and Kurdish text correctly.
    const csv = "﻿" + [header, ...lines].map((line) => line.map(cell).join(",")).join("\r\n");
    const url = URL.createObjectURL(new Blob([csv], { type: "text/csv;charset=utf-8" }));
    const link = document.createElement("a");
    link.href = url;
    link.download = `wasla-payments-${format.today}.csv`;
    document.body.appendChild(link);
    link.click();
    link.remove();
    setTimeout(() => URL.revokeObjectURL(url), 1000);
  };

  const totals = data?.totals;
  return (
    <PageContainer>
      <PageHeader
        title={t("pages.payments")}
        description={t("dealsPayments.description")}
        actions={
          <Button variant="outline" disabled={!data || data.rows.length === 0} onClick={exportCsv}>
            {t("dealsPayments.exportCsv")}
          </Button>
        }
      />
      {totals && (
        <StatRow
          stats={[
            // A creator is owed everything not yet confirmed; a brand owes what it has not yet marked paid.
            isCreator
              ? { label: t("dealsPayments.owedToYou"), value: <Money amount={totals.outstanding} />, hint: countText(totals.outstandingCount) }
              : { label: t("dealsPayments.owed"), value: <Money amount={totals.owed} />, hint: countText(totals.owedCount) },
            { label: t("dealsPayments.confirmed"), value: <Money amount={totals.confirmed} />, hint: countText(totals.confirmedCount) },
            { label: t("dealsPayments.markedPaid"), value: <Money amount={totals.markedPaid} />, hint: countText(totals.markedPaidCount) },
            {
              label: t("dealsPayments.overdue"),
              value: <Money amount={totals.overdue} className={cn(totals.overdue > 0 && "text-error")} />,
              hint:
                totals.overdueCount > 0
                  ? `${countText(totals.overdueCount)}${t("dealsTerms.listSeparator")}${
                      totals.overdueMaxDays === 1 ? t("dealsCommon.lateOneDay") : t("dealsCommon.lateDays", { days: format.count(totals.overdueMaxDays) })
                    }`
                  : t("dealsPayments.noneOverdue"),
              tone: totals.overdueCount > 0 ? "error" : "default",
            },
          ]}
        />
      )}
      <div role="tablist" aria-label={t("dealsPayments.tabsLabel")} className="tabs tabs-border flex-nowrap overflow-x-auto whitespace-nowrap">
        {TABS.map((id) => (
          <button
            key={id}
            type="button"
            role="tab"
            aria-selected={tab === id}
            className={cn("tab min-h-11", tab === id && "tab-active font-semibold")}
            onClick={() => setTab(id)}
          >
            {id === "all" ? t("dealsPayments.tabAll") : t(`status.payment_${id}`)}
          </button>
        ))}
      </div>
      <ErrorNote error={error ?? confirm.error} />
      {!data && loading && (
        <div role="status" aria-label={t("common.loading")} className="flex flex-col gap-3">
          <div className="skeleton h-24 w-full" />
          <div className="skeleton h-12 w-full" />
          <div className="skeleton h-12 w-full" />
        </div>
      )}
      {data && (
        <div className={cn("transition-opacity", loading && "opacity-60")} aria-busy={loading}>
          <DataTable
            caption={t("pages.payments")}
            columns={columns}
            rows={data.rows}
            rowKey={(row) => row.payment.id}
            empty={
              <EmptyState
                icon={<CashIcon />}
                title={tab === "all" ? t("dealsPayments.emptyTitle") : t("dealsPayments.emptyTabTitle")}
                description={tab === "all" ? t("dealsPayments.emptyText") : t("dealsPayments.emptyTabText")}
              />
            }
          />
        </div>
      )}
      <p className="text-sm text-base-content/70">{t("dealsWork.moneyNote")}</p>

      <Dialog open={paying !== null} onClose={() => setPaying(null)} title={t("dealsPayments.markPaidTitle")}>
        {paying && (
          <>
            <p className="text-base-content/70">
              {t("dealsPayments.markPaidText", { name: otherName(paying) })} <Money amount={paying.payment.amount} className="font-semibold text-base-content" />
            </p>
            <MarkPaidForm
              paymentId={paying.payment.id}
              primary
              onCancel={() => setPaying(null)}
              onDone={async () => {
                const name = otherName(paying);
                setPaying(null);
                show(t("dealsWork.markedPaidToast", { name }));
                await reload();
              }}
            />
          </>
        )}
      </Dialog>
      {toast}
    </PageContainer>
  );
}
