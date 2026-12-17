"use client";

import { useState } from "react";
import { Money } from "@/components/shared/Money";
import { StatusBadge } from "@/components/shared/StatusBadge";
import { Button } from "@/components/ui/button";
import { Card } from "@/components/ui/card";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { useI18n } from "@/i18n/I18nProvider";
import { getDataSource, type DealDetail, type FileRef, type Payment } from "@/lib/data";
import { useAction } from "@/lib/data/hooks";
import { cn } from "@/lib/utils";
import { partyNames, useDealFormat } from "./format";
import { ErrorNote, FileChip, FileUpload } from "./parts";

/** The brand records a payment it made: an optional transfer reference and receipt. */
export function MarkPaidForm({
  paymentId,
  onDone,
  onCancel,
  primary = false,
}: {
  paymentId: string;
  onDone: (payment: Payment) => void;
  /** Shows a second button, for use in a dialog. */
  onCancel?: () => void;
  primary?: boolean;
}) {
  const { t } = useI18n();
  const ds = getDataSource();
  const [reference, setReference] = useState("");
  const [receipt, setReceipt] = useState<FileRef | null>(null);
  const mark = useAction(() => ds.payments.markPaid(paymentId, { reference, receipt }));
  const referenceId = `reference-${paymentId}`;
  return (
    <form
      className="flex flex-col gap-3"
      onSubmit={async (event) => {
        event.preventDefault();
        const paid = await mark.run();
        if (paid) onDone(paid);
      }}
    >
      <div className="space-y-2">
        <Label htmlFor={referenceId}>{t("dealsWork.referenceLabel")}</Label>
        <Input
          id={referenceId}
          type="text"
          dir="auto"
          value={reference}
          placeholder={t("dealsWork.referencePlaceholder")}
          onChange={(event) => setReference(event.target.value)}
        />
      </div>
      <FileUpload label={t("dealsWork.receiptLabel")} value={receipt} onChange={setReceipt} purpose="PAYMENT_RECEIPT" accept="image/*,application/pdf" />
      <ErrorNote error={mark.error} />
      <div className={cn("flex flex-wrap gap-2", onCancel && "modal-action mt-0")}>
        {onCancel && (
          <Button variant="ghost" onClick={onCancel}>
            {t("dealsCommon.notNow")}
          </Button>
        )}
        <Button type="submit" variant={primary ? "default" : "outline"} block={!onCancel} disabled={mark.pending}>
          {t("dealsWork.markAsPaid")}
        </Button>
      </div>
    </form>
  );
}

/** One payment of a deal with the step the viewer can take on it. */
export function PaymentCard({
  deal,
  payment,
  live,
  reload,
  notify,
}: {
  deal: DealDetail;
  payment: Payment;
  live: boolean;
  reload: () => Promise<void>;
  notify: (message: string) => void;
}) {
  const { t, locale } = useI18n();
  const format = useDealFormat();
  const ds = getDataSource();
  const names = partyNames(deal, locale);
  const isBrand = deal.viewerParty === "brand";
  const isCreator = deal.viewerParty === "creator";
  const unpaid = payment.state === "pending" || payment.state === "overdue";
  const confirm = useAction(() => ds.payments.confirm(payment.id));

  return (
    <Card className={cn("gap-3", payment.state === "overdue" && "border-error", live && isCreator && payment.state === "marked_paid" && "border-primary")}>
      <div className="flex flex-wrap items-center justify-between gap-2">
        <h3 className="text-lg font-semibold">
          {t("dealsWork.paymentOf", { n: format.count(payment.sequence), total: format.count(deal.payments.length) })}
        </h3>
        <StatusBadge kind="payment" state={payment.state} />
      </div>
      <div className="text-2xl font-bold">
        <Money amount={payment.amount} />
      </div>
      <p className="text-sm text-base-content/70">
        {t("dealsWork.dueOn", { date: format.day(payment.dueDate) })} · {t(`dealsCommon.trigger_${payment.trigger}`)}
        {payment.state === "overdue" && <span className="font-medium text-error"> · {format.relative(payment.dueDate)}</span>}
        {payment.markedPaidAt && (
          <>
            {" · "}
            {isBrand
              ? t("dealsWork.youMarkedPaidOn", { date: format.day(payment.markedPaidAt) })
              : t("dealsWork.markedPaidOn", { name: names.brand, date: format.day(payment.markedPaidAt) })}
          </>
        )}
        {payment.reference && (
          <>
            {" · "}
            {t("dealsWork.reference")} <bdi>{payment.reference}</bdi>
          </>
        )}
        {payment.confirmedAt && (
          <>
            {" · "}
            {isCreator
              ? t("dealsWork.youConfirmedOn", { date: format.day(payment.confirmedAt) })
              : t("dealsWork.confirmedOn", { name: names.creator, date: format.day(payment.confirmedAt) })}
          </>
        )}
      </p>
      {payment.receipt && <FileChip file={payment.receipt} className="w-fit" />}

      {live && isBrand && unpaid && (
        <MarkPaidForm
          paymentId={payment.id}
          primary={payment.state === "overdue"}
          onDone={async () => {
            notify(t("dealsWork.markedPaidToast", { name: names.creator }));
            await reload();
          }}
        />
      )}
      {live && isBrand && payment.state === "marked_paid" && (
        <p className="text-sm text-base-content/70">{t("dealsWork.waitingToConfirm", { name: names.creator })}</p>
      )}
      {live && isCreator && unpaid && <p className="text-sm text-base-content/70">{t("dealsWork.waitingToPay", { name: names.brand })}</p>}
      {live && isCreator && payment.state === "marked_paid" && (
        <>
          <p className="text-sm">{t("dealsWork.confirmHint", { name: names.brand })}</p>
          <ErrorNote error={confirm.error} />
          <Button
            block
            disabled={confirm.pending}
            onClick={async () => {
              if (await confirm.run()) {
                notify(t("dealsWork.confirmedToast"));
                await reload();
              }
            }}
          >
            {t("dealsWork.confirmReceipt")}
          </Button>
        </>
      )}
    </Card>
  );
}
