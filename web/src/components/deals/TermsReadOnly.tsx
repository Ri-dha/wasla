"use client";

import { CheckIcon } from "@/components/shared/icons";
import { Money } from "@/components/shared/Money";
import { Card } from "@/components/ui/card";
import { useI18n } from "@/i18n/I18nProvider";
import type { DealDetail } from "@/lib/data";
import { useDealFormat } from "./format";
import { useEditorName } from "./TermsSide";

/** The terms as agreed (or as they stood when the deal stopped), with nothing to edit. */
export function TermsReadOnly({ deal }: { deal: DealDetail }) {
  const { t } = useI18n();
  const format = useDealFormat();
  const editorName = useEditorName(deal);
  const { terms } = deal;
  const version = format.count(terms.version);
  return (
    <Card className="gap-5 sm:p-7">
      <div className="flex flex-wrap items-baseline justify-between gap-2">
        <h2 className="text-xl font-semibold">
          {terms.lockedAt ? t("dealsTerms.lockedTitle", { version }) : t("dealsTerms.draftTitle", { version })}
        </h2>
        <span className="text-sm text-base-content/70">
          {t("dealsTerms.editedBy", { name: editorName(terms), date: format.dayTime(terms.createdAt) })}
        </span>
      </div>
      {terms.lockedAt ? (
        <div role="note" className="alert alert-success alert-soft text-sm">
          <CheckIcon className="flex-none" />
          <span>{t("dealsTerms.lockedNote", { date: format.day(terms.lockedAt) })}</span>
        </div>
      ) : (
        <p className="text-sm text-base-content/70">{t("dealsTerms.neverLocked")}</p>
      )}

      <div className="overflow-x-auto">
        <table className="table">
          <caption className="sr-only">{t("dealsTerms.deliverables")}</caption>
          <thead>
            <tr>
              <th scope="col">{t("dealsTerms.colDeliverable")}</th>
              <th scope="col">{t("dealsTerms.colType")}</th>
              <th scope="col">{t("dealsTerms.colPlatform")}</th>
              <th scope="col">{t("dealsTerms.colDue")}</th>
            </tr>
          </thead>
          <tbody>
            {terms.deliverables.map((deliverable, index) => (
              <tr key={index}>
                <th scope="row" className="font-medium">
                  <bdi>{deliverable.title}</bdi>
                </th>
                <td>{t(`dealsCommon.type_${deliverable.type}`)}</td>
                <td>{t(`dealsCommon.platform_${deliverable.platform}`)}</td>
                <td className="whitespace-nowrap">{format.day(deliverable.dueDate)}</td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>

      <dl className="grid gap-x-6 gap-y-4 sm:grid-cols-2">
        <div>
          <dt className="text-sm text-base-content/70">{t("dealsTerms.totalPrice")}</dt>
          <dd className="text-lg font-semibold">
            <Money amount={terms.price} />
          </dd>
        </div>
        <div>
          <dt className="text-sm text-base-content/70">{t("dealsTerms.revisions")}</dt>
          <dd className="text-lg font-semibold tabular-nums">{format.count(terms.revisions)}</dd>
        </div>
        <div className="sm:col-span-2">
          <dt className="text-sm text-base-content/70">{t("dealsTerms.usageRights")}</dt>
          <dd>{t(`dealsTerms.rights_${terms.usageRights}`)}</dd>
        </div>
      </dl>

      <div className="overflow-x-auto">
        <table className="table">
          <caption className="pb-2 text-start text-sm font-medium text-base-content">{t("dealsTerms.paymentSchedule")}</caption>
          <thead>
            <tr>
              <th scope="col">{t("dealsTerms.colPayment")}</th>
              <th scope="col">{t("dealsTerms.colAmount")}</th>
              <th scope="col">{t("dealsTerms.colDue")}</th>
            </tr>
          </thead>
          <tbody>
            {terms.payments.map((payment, index) => (
              <tr key={index}>
                <th scope="row" className="font-normal">
                  {t("dealsTerms.paymentN", { n: format.count(index + 1) })}
                  <span className="text-base-content/70"> · {t(`dealsCommon.trigger_${payment.trigger}`)}</span>
                </th>
                <td>
                  <Money amount={payment.amount} />
                </td>
                <td className="whitespace-nowrap">{format.day(payment.dueDate)}</td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>
      <p className="text-sm text-base-content/70">{t("dealsTerms.lockExplained")}</p>
    </Card>
  );
}
