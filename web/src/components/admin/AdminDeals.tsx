"use client";

import { useRouter, useSearchParams } from "next/navigation";
import { useEffect, useRef, useState } from "react";
import { EmptyState } from "@/components/layout/EmptyState";
import { PageContainer } from "@/components/layout/PageContainer";
import { PageHeader } from "@/components/layout/PageHeader";
import { SplitLayout } from "@/components/layout/SplitLayout";
import { DataTable, type Column } from "@/components/shared/DataTable";
import { Money } from "@/components/shared/Money";
import { StatusBadge } from "@/components/shared/StatusBadge";
import { useI18n } from "@/i18n/I18nProvider";
import { getDataSource, textOf, type AdminDealRow } from "@/lib/data";
import { useData } from "@/lib/data/hooks";
import { routes } from "@/lib/routes";
import { cn } from "@/lib/utils";
import { ErrorAlert, TableSkeleton, useRelativeDay } from "./adminBits";
import { DealPanel } from "./DealPanel";

/** Deals and disputes (/admin/deals). `?deal=<id>` opens that deal in the side panel. */
export function AdminDeals() {
  const { t, locale } = useI18n();
  const ds = getDataSource();
  const router = useRouter();
  const selectedId = useSearchParams().get("deal");
  const relativeDay = useRelativeDay();
  const [disputesOnly, setDisputesOnly] = useState(false);
  const deals = useData("admin-deals", () => ds.admin.listDeals({ disputesOnly }), [disputesOnly]);

  // On a phone the panel sits under the table: bring it into view when a deal is picked.
  const panel = useRef<HTMLDivElement>(null);
  const picked = useRef(false);
  useEffect(() => {
    if (picked.current && selectedId) panel.current?.scrollIntoView({ block: "nearest", behavior: "smooth" });
    picked.current = false;
  }, [selectedId]);
  const open = (dealId: string) => {
    picked.current = true;
    router.replace(routes.adminDeal(locale, dealId), { scroll: false });
  };

  const columns: Column<AdminDealRow>[] = [
    {
      id: "brand",
      header: t("adminDeals.colBrand"),
      rowHeader: true,
      cell: (row) => {
        const selected = row.deal.id === selectedId;
        return (
          <button
            type="button"
            aria-pressed={selected}
            aria-label={t("adminDeals.openDeal", { brand: textOf(row.brand, "name", locale), creator: textOf(row.creator, "displayName", locale) })}
            className={cn(
              "min-h-9 border-s-2 border-transparent ps-2 text-start font-semibold hover:underline",
              selected && "border-primary text-primary",
            )}
            onClick={() => open(row.deal.id)}
          >
            {textOf(row.brand, "name", locale)}
          </button>
        );
      },
    },
    { id: "creator", header: t("adminDeals.colCreator"), cell: (row) => textOf(row.creator, "displayName", locale) },
    { id: "state", header: t("adminDeals.colState"), cell: (row) => <StatusBadge kind="deal" state={row.deal.state} /> },
    { id: "total", header: t("adminDeals.colTotal"), numeric: true, cell: (row) => <Money amount={row.deal.totalPrice} /> },
    {
      id: "raised",
      header: t("adminDeals.colRaised"),
      numeric: true,
      cell: (row) =>
        row.deal.state === "disputed" && row.deal.dispute ? (
          relativeDay(row.deal.dispute.raisedAt, { always: true })
        ) : (
          <span className="text-base-content/70">{t("adminDeals.none")}</span>
        ),
    },
  ];

  return (
    <PageContainer>
      <PageHeader
        title={t("pages.adminDeals")}
        description={t("adminDeals.description")}
        actions={
          <label className="flex min-h-11 cursor-pointer items-center gap-2">
            <input type="checkbox" className="toggle toggle-primary" checked={disputesOnly} onChange={(event) => setDisputesOnly(event.target.checked)} />
            {t("adminDeals.disputesOnly")}
          </label>
        }
      />
      <SplitLayout
        wideSide
        side={
          <div ref={panel} className="flex scroll-mt-4 flex-col gap-4">
            {selectedId ? (
              <DealPanel key={selectedId} dealId={selectedId} onSettled={() => void deals.reload()} />
            ) : (
              <EmptyState title={t("adminDeals.pickTitle")} description={t("adminDeals.pickBody")} className="py-8" />
            )}
          </div>
        }
      >
        {deals.error && !deals.data ? (
          <ErrorAlert error={deals.error} />
        ) : !deals.data ? (
          <TableSkeleton />
        ) : (
          <DataTable
            columns={columns}
            rows={deals.data}
            rowKey={(row) => row.deal.id}
            selectedRowId={selectedId}
            onRowClick={(row) => open(row.deal.id)}
            caption={t("pages.adminDeals")}
            empty={
              <EmptyState
                title={disputesOnly ? t("adminDeals.emptyDisputesTitle") : t("adminDeals.emptyTitle")}
                description={disputesOnly ? t("adminDeals.emptyDisputesBody") : undefined}
              />
            }
          />
        )}
      </SplitLayout>
    </PageContainer>
  );
}
