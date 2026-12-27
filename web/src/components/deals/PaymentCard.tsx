"use client";

import { useEffect, useRef, useState } from "react";
import { Money } from "@/components/shared/Money";
import { StatusBadge } from "@/components/shared/StatusBadge";
import { Button } from "@/components/ui/button";
import { Card } from "@/components/ui/card";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { useI18n } from "@/i18n/I18nProvider";
import { getDataSource, type DealDetail, type DealPayment, type FileRef } from "@/lib/data";
import { useAction } from "@/lib/data/hooks";
import { cn } from "@/lib/utils";
import { PAYMENT_ANCHOR, partyNames, useDealFormat } from "./format";
import { Dialog, ErrorNote, FileChip, FileUpload } from "./parts";

const MAX_NOTE = 500;

/** The brand records a payment it made: an optional transfer reference and receipt. */
export function MarkPaidForm({
  paymentId,
  onDone,
  onCancel,
  primary = false,
}: {
  paymentId: string;
  onDone: (payment: DealPayment) => void;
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
          maxLength={120}
          value={reference}
          placeholder={t("dealsWork.referencePlaceholder")}
          onChange={(event) => setReference(event.target.value)}
        />
      </div>
      <FileUpload label={t("dealsWork.receiptLabel")} value={receipt} onChange={setReceipt} purpose="PAYMENT_RECEIPT" accept="image/jpeg,image/png,application/pdf" />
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

/** The creator says the money has not arrived: the payment goes back to pending with their note. */
function NotReceivedDialog({ payment, brandName, onClose, onDone }: { payment: DealPayment; brandName: string; onClose: () => void; onDone: () => void }) {
  const { t } = useI18n();
  const ds = getDataSource();
  const [note, setNote] = useState("");
  const report = useAction((text: string) => ds.payments.reportNotReceived(payment.id, text));
  const noteId = `not-received-${payment.id}`;
  return (
    <form
      className="flex flex-col gap-3"
      onSubmit={async (event) => {
        event.preventDefault();
        if (note.trim() && (await report.run(note.trim()))) onDone();
      }}
    >
      <p className="text-base-content/70">{t("dealsWork.notReceivedText", { name: brandName })}</p>
      <div className="space-y-2">
        <Label htmlFor={noteId}>{t("dealsWork.notReceivedNoteLabel")}</Label>
        <textarea id={noteId} className="textarea w-full" rows={3} maxLength={MAX_NOTE} required dir="auto" value={note} onChange={(event) => setNote(event.target.value)} />
      </div>
      <ErrorNote error={report.error} />
      <div className="modal-action mt-0 flex flex-wrap gap-2">
        <Button variant="ghost" onClick={onClose}>
          {t("dealsCommon.notNow")}
        </Button>
        <Button type="submit" disabled={report.pending || !note.trim()}>
          {t("dealsWork.notReceivedSend")}
        </Button>
      </div>
    </form>
  );
}

/** One payment of a deal with the steps the viewer can take on it. */
export function PaymentCard({
  deal,
  payment,
  live,
  anchor = false,
  reload,
  notify,
}: {
  deal: DealDetail;
  payment: DealPayment;
  live: boolean;
  /** The Deals list links to this card. */
  anchor?: boolean;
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
  const { can } = payment;
  const confirm = useAction(() => ds.payments.confirm(payment.id));
  const takeBack = useAction(() => ds.payments.unmark(payment.id));
  const [reporting, setReporting] = useState(false);
  const card = useRef<HTMLDivElement>(null);

  // The card only exists once the deal has loaded, so the browser's own jump to the fragment misses it.
  // The fragment is dropped after the jump: the next payment to act on must not pull the page to itself.
  useEffect(() => {
    if (!anchor || window.location.hash !== `#${PAYMENT_ANCHOR}`) return;
    card.current?.scrollIntoView({ block: "center" });
    card.current?.querySelector<HTMLElement>("input, button")?.focus({ preventScroll: true });
    window.history.replaceState(window.history.state, "", window.location.pathname + window.location.search);
  }, [anchor]);

  return (
    <div ref={card} id={anchor ? PAYMENT_ANCHOR : undefined}>
      <Card className={cn("gap-3", payment.state === "overdue" && "border-error", can.confirm && "border-primary")}>
        <div className="flex flex-wrap items-center justify-between gap-2">
          <h3 className="text-lg font-semibold">
            {t("dealsWork.paymentOf", { n: format.count(payment.sequence), total: format.count(deal.payments.length) })}
          </h3>
          <StatusBadge kind="payment" state={payment.state} />
          {payment.closedByAdminAt && <span className="badge badge-soft badge-neutral whitespace-nowrap">{t("dealsPayments.closedByAdmin")}</span>}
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
        {payment.notReceivedNote && (
          <div role="note" className="rounded-lg bg-warning/10 p-3 text-sm">
            <p className="font-medium">{isCreator ? t("dealsWork.notReceivedYours") : t("dealsWork.notReceivedFrom", { name: names.creator })}</p>
            <p dir="auto" className="whitespace-pre-line break-words">
              {payment.notReceivedNote}
            </p>
          </div>
        )}

        {can.markPaid && (
          <MarkPaidForm
            paymentId={payment.id}
            primary={payment.state === "overdue"}
            onDone={async () => {
              notify(t("dealsWork.markedPaidToast", { name: names.creator }));
              await reload();
            }}
          />
        )}
        {live && !isCreator && payment.state === "marked_paid" && (
          <p className="text-sm text-base-content/70">{t("dealsWork.waitingToConfirm", { name: names.creator })}</p>
        )}
        {live && isCreator && unpaid && <p className="text-sm text-base-content/70">{t("dealsWork.waitingToPay", { name: names.brand })}</p>}
        {can.confirm && <p className="text-sm">{t("dealsWork.confirmHint", { name: names.brand })}</p>}
        {payment.autoConfirmsOn && (
          <p className="text-sm text-base-content/70">
            {isCreator
              ? t("dealsWork.autoConfirmsYou", { date: format.day(payment.autoConfirmsOn) })
              : t("dealsWork.autoConfirms", { name: names.creator, date: format.day(payment.autoConfirmsOn) })}
          </p>
        )}
        <ErrorNote error={confirm.error ?? takeBack.error} />
        {can.unmark && (
          <Button
            variant="ghost"
            size="sm"
            className="w-fit"
            disabled={takeBack.pending}
            onClick={async () => {
              if (await takeBack.run()) {
                notify(t("dealsWork.takenBackToast"));
                await reload();
              }
            }}
          >
            {t("dealsWork.takeBack")}
          </Button>
        )}
        {can.confirm && (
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
        )}
        {can.reportNotReceived && (
          <Button variant="ghost" size="sm" className="w-fit self-center" disabled={confirm.pending} onClick={() => setReporting(true)}>
            {t("dealsWork.notReceived")}
          </Button>
        )}
        {(can.reportNotReceived || reporting) && (
          <Dialog open={reporting} onClose={() => setReporting(false)} title={t("dealsWork.notReceivedTitle")}>
            <NotReceivedDialog
              payment={payment}
              brandName={names.brand}
              onClose={() => setReporting(false)}
              onDone={async () => {
                setReporting(false);
                notify(t("dealsWork.notReceivedToast"));
                await reload();
              }}
            />
          </Dialog>
        )}
      </Card>
    </div>
  );
}
