"use client";

import Link from "next/link";
import { useId, useState } from "react";
import { useFormat } from "@/components/reports/format";
import { WarningIcon } from "@/components/shared/icons";
import { Money } from "@/components/shared/Money";
import { StatusBadge } from "@/components/shared/StatusBadge";
import { Button } from "@/components/ui/button";
import { Card } from "@/components/ui/card";
import { useI18n, type I18nKey } from "@/i18n/I18nProvider";
import { getDataSource, textOf, type DealDetail, type DisputeOutcome, type PaymentState } from "@/lib/data";
import { useAction, useData } from "@/lib/data/hooks";
import { routes } from "@/lib/routes";
import { ErrorAlert, SuccessAlert } from "./adminBits";
import { HistoryPanel } from "./HistoryPanel";

const OUTCOMES: DisputeOutcome[] = ["return_to_active", "complete", "cancel"];
const OUTCOME_LABEL: Record<DisputeOutcome | "withdrawn", I18nKey> = {
  return_to_active: "adminDeals.outcomeReturn",
  complete: "adminDeals.outcomeComplete",
  cancel: "adminDeals.outcomeCancel",
  withdrawn: "adminDeals.outcomeWithdrawn",
};
const OUTCOME_DONE: Record<DisputeOutcome, I18nKey> = {
  return_to_active: "adminDeals.settledReturn",
  complete: "adminDeals.settledComplete",
  cancel: "adminDeals.settledCancel",
};
const PAYMENT_LABEL: Record<PaymentState, I18nKey> = {
  pending: "status.payment_pending",
  marked_paid: "status.payment_marked_paid",
  confirmed: "status.payment_confirmed",
  overdue: "status.payment_overdue",
};

/** The side panel for one deal: the dispute, the key facts, links to the full record, and the settle form. */
export function DealPanel({ dealId, onSettled }: { dealId: string; onSettled: () => void }) {
  const { t } = useI18n();
  const ds = getDataSource();
  const deal = useData(`admin-deal:${dealId}`, () => ds.admin.getDeal(dealId), [dealId]);
  const [justSettled, setJustSettled] = useState<DisputeOutcome | null>(null);
  const [changes, setChanges] = useState(0);

  if (deal.error && !deal.data) return <ErrorAlert error={deal.error} />;
  if (!deal.data) return <div role="status" aria-label={t("common.loading")} className="h-80 w-full skeleton" />;
  return (
    <>
      {justSettled && <SuccessAlert>{t(OUTCOME_DONE[justSettled])}</SuccessAlert>}
      <DealFacts detail={deal.data} />
      {deal.data.can.settleDispute && (
        <SettleForm
          deal={deal.data}
          onSettled={(outcome) => {
            setJustSettled(outcome);
            setChanges((n) => n + 1);
            void deal.reload();
            onSettled();
          }}
        />
      )}
      <HistoryPanel subject="deal" id={dealId} refresh={changes} />
    </>
  );
}

function DealFacts({ detail }: { detail: DealDetail }) {
  const { t, locale } = useI18n();
  const format = useFormat();
  const { deal, terms } = detail;
  const brand = textOf(detail.brand, "name", locale);
  const creator = textOf(detail.creator, "displayName", locale);
  const dispute = deal.dispute;
  const raisedBy = dispute ? (dispute.raisedBy === "brand" ? brand : creator) : "";

  return (
    <Card className="gap-3.5">
      <div className="flex flex-wrap items-start justify-between gap-2">
        <h2 className="text-lg font-semibold">{t("adminCommon.dealParties", { brand, creator })}</h2>
        <StatusBadge kind="deal" state={deal.state} />
      </div>
      {dispute && deal.state === "disputed" && (
        <div role="alert" className="alert alert-error alert-soft items-start text-sm">
          <WarningIcon className="flex-none" />
          <span>
            <strong>{t("adminDeals.raisedBy", { name: raisedBy, when: format.day(dispute.raisedAt) })}</strong> <q dir="auto">{dispute.reason}</q>
          </span>
        </div>
      )}
      {dispute?.settledAt && dispute.outcome && (
        <div className="rounded-box bg-base-200 px-3 py-2 text-sm">
          <p className="font-medium">{t("adminDeals.settledOn", { when: format.day(dispute.settledAt), outcome: t(OUTCOME_LABEL[dispute.outcome]) })}</p>
          <p className="text-base-content/70">
            {t("adminDeals.raisedBy", { name: raisedBy, when: format.day(dispute.raisedAt) })} <q dir="auto">{dispute.reason}</q>
          </p>
          {dispute.adminNote && (
            <p>
              <span className="text-base-content/70">{t("adminDeals.adminNote")}</span> <bdi>{dispute.adminNote}</bdi>
            </p>
          )}
        </div>
      )}
      <dl className="grid grid-cols-[max-content_1fr] gap-x-6 gap-y-2 text-sm">
        <dt className="text-base-content/70">{t("adminDeals.factCampaign")}</dt>
        <dd>
          <Link href={routes.campaign(locale, detail.campaign.id)} className="link link-hover">
            {textOf(detail.campaign, "title", locale)}
          </Link>
        </dd>
        <dt className="text-base-content/70">{t("adminDeals.factTerms")}</dt>
        <dd>
          {terms.lockedAt
            ? t("adminDeals.termsLocked", { version: format.number(terms.version), when: format.day(terms.lockedAt) })
            : t("adminDeals.termsDraft", { version: format.number(terms.version) })}
        </dd>
        <dt className="text-base-content/70">{t("adminDeals.factTotal")}</dt>
        <dd>
          <Money amount={deal.totalPrice} />
        </dd>
        <dt className="text-base-content/70">{t("adminDeals.factDeliverables")}</dt>
        <dd>
          {detail.deliverablesTotal === 0
            ? t("adminDeals.none")
            : t("adminDeals.deliverablesApproved", { x: format.number(detail.deliverablesApproved), y: format.number(detail.deliverablesTotal) })}
        </dd>
        {detail.payments.map((payment) => (
          <PaymentFact key={payment.id} label={t("adminDeals.factPayment", { n: format.number(payment.sequence) })}>
            <Money amount={payment.amount} /> · {t(PAYMENT_LABEL[payment.state])}
            {payment.state === "marked_paid" && <>, {t("adminDeals.notConfirmed")}</>}
            {payment.closedByAdminAt && <>, {t("adminDeals.paymentClosed")}</>}
            <span className="block text-base-content/70">{t("adminDeals.due", { when: format.day(payment.dueDate) })}</span>
          </PaymentFact>
        ))}
      </dl>
      <div className="flex flex-wrap gap-2">
        <Link href={routes.deal(locale, deal.id)} className="btn min-h-11 btn-outline btn-sm">
          {t("adminDeals.openFull")}
        </Link>
        <Link href={routes.dealMessages(locale, deal.id)} className="btn min-h-11 btn-outline btn-sm">
          {t("adminDeals.readMessages")}
        </Link>
      </div>
    </Card>
  );
}

function PaymentFact({ label, children }: { label: string; children: React.ReactNode }) {
  return (
    <>
      <dt className="text-base-content/70">{label}</dt>
      <dd>{children}</dd>
    </>
  );
}

function SettleForm({ deal, onSettled }: { deal: DealDetail; onSettled: (outcome: DisputeOutcome) => void }) {
  const dealId = deal.deal.id;
  const { t, locale } = useI18n();
  const ds = getDataSource();
  const outcomeId = useId();
  const noteId = useId();
  const [outcome, setOutcome] = useState<DisputeOutcome>("return_to_active");
  const [note, setNote] = useState("");
  const [noteMissing, setNoteMissing] = useState(false);
  const settle = useAction((input: { outcome: DisputeOutcome; note: string }) => ds.admin.settleDispute(dealId, input));

  return (
    <Card>
      <form
        className="flex flex-col gap-3.5"
        onSubmit={async (event) => {
          event.preventDefault();
          if (!note.trim()) return setNoteMissing(true);
          const result = await settle.run({ outcome, note });
          if (result) onSettled(outcome);
        }}
      >
        <h3 className="text-lg font-semibold">{t("adminDeals.settleTitle")}</h3>
        <div className="flex flex-col gap-1.5">
          <label htmlFor={outcomeId} className="text-sm font-medium">
            {t("adminDeals.outcome")}
          </label>
          <select id={outcomeId} className="select h-11 w-full" value={outcome} onChange={(event) => setOutcome(event.target.value as DisputeOutcome)}>
            {OUTCOMES.map((value) => (
              <option key={value} value={value}>
                {t(OUTCOME_LABEL[value])}
              </option>
            ))}
          </select>
        </div>
        <div className="flex flex-col gap-1.5">
          <label htmlFor={noteId} className="text-sm font-medium">
            {t("adminDeals.note")}
          </label>
          <textarea
            id={noteId}
            className="textarea w-full aria-invalid:textarea-error"
            rows={3}
            placeholder={t("adminDeals.notePlaceholder")}
            value={note}
            aria-required="true"
            aria-invalid={noteMissing}
            onChange={(event) => {
              setNote(event.target.value);
              setNoteMissing(false);
            }}
          />
          {noteMissing && (
            <p role="alert" className="text-sm text-error">
              {t("adminDeals.noteRequired")}
            </p>
          )}
        </div>
        {settle.error && <ErrorAlert error={settle.error} />}
        <div className="flex flex-wrap items-center justify-between gap-2">
          <p className="flex flex-wrap items-center gap-x-2 gap-y-1 text-sm">
            <span className="text-base-content/70">{t("adminDeals.suspendUser")}</span>
            <Link href={routes.adminUser(locale, deal.brand.userId)} className="link inline-flex min-h-11 items-center link-hover font-medium">
              {textOf(deal.brand, "name", locale)}
            </Link>
            <span aria-hidden="true" className="text-base-content/40">
              ·
            </span>
            <Link href={routes.adminUser(locale, deal.creator.userId)} className="link inline-flex min-h-11 items-center link-hover font-medium">
              {textOf(deal.creator, "displayName", locale)}
            </Link>
          </p>
          <Button type="submit" disabled={settle.pending}>
            {t("adminDeals.settle")}
          </Button>
        </div>
        <p className="text-sm text-base-content/70">{t("adminDeals.settleHint")}</p>
      </form>
    </Card>
  );
}
