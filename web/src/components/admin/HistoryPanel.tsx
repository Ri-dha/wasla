"use client";

import { useFormat } from "@/components/reports/format";
import { Card } from "@/components/ui/card";
import { useI18n, type I18nKey } from "@/i18n/I18nProvider";
import { getDataSource, type AuditSubject } from "@/lib/data";
import { useData } from "@/lib/data/hooks";
import { ErrorAlert } from "./adminBits";

const ENTITY_LABEL: Record<string, I18nKey> = {
  deal: "adminCommon.historyDeal",
  contract_terms: "adminCommon.historyTerms",
  deliverable: "adminCommon.historyDeliverable",
  payment: "adminCommon.historyPayment",
  campaign: "adminCommon.historyCampaign",
  user: "adminCommon.historyUser",
  account_document: "adminCommon.historyDocument",
};

/**
 * Who changed what and when on one deal, campaign or user, oldest first. `refresh` is any value
 * that changes when the page has just changed the subject, so the list is read again.
 */
export function HistoryPanel({ subject, id, refresh = 0, bare = false }: { subject: AuditSubject; id: string; refresh?: number; bare?: boolean }) {
  const { t } = useI18n();
  const format = useFormat();
  const ds = getDataSource();
  const rows = useData(`admin-history:${subject}:${id}`, () => ds.admin.history(subject, id), [subject, id, refresh]);

  const body =
    rows.error && !rows.data ? (
      <ErrorAlert error={rows.error} />
    ) : !rows.data ? (
      <div role="status" aria-label={t("common.loading")} className="h-16 w-full skeleton" />
    ) : rows.data.length === 0 ? (
      <p className="text-sm text-base-content/70">{t("adminCommon.historyEmpty")}</p>
    ) : (
      <ol className="flex max-h-72 flex-col gap-2 overflow-y-auto text-sm">
        {rows.data.map((row) => (
          <li key={row.id} className="border-s-2 border-base-300 ps-3">
            <span className="block">
              <span className="font-medium">{ENTITY_LABEL[row.entityType] ? t(ENTITY_LABEL[row.entityType]) : row.entityType}</span>{" "}
              <bdi dir="ltr" className="font-mono text-xs">
                {row.action}
              </bdi>
              {row.to && row.to !== row.from && (
                <>
                  {" · "}
                  <bdi dir="ltr" className="text-base-content/70">
                    {row.from ? `${row.from.toLowerCase()} → ${row.to.toLowerCase()}` : row.to.toLowerCase()}
                  </bdi>
                </>
              )}
            </span>
            <span className="block text-base-content/70">
              <bdi>{row.actorName ?? t("adminCommon.historySystem")}</bdi> · <time dateTime={row.at}>{format.dayTime(row.at)}</time>
            </span>
          </li>
        ))}
      </ol>
    );

  if (bare) {
    return (
      <section className="flex flex-col gap-3 border-t border-base-300 pt-4">
        <h3 className="font-semibold">{t("adminCommon.historyTitle")}</h3>
        {body}
      </section>
    );
  }
  return (
    <Card className="gap-3">
      <h3 className="text-lg font-semibold">{t("adminCommon.historyTitle")}</h3>
      {body}
    </Card>
  );
}
