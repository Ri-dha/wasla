"use client";

import { useRef, useState } from "react";
import { FileIcon } from "@/components/shared/icons";
import { Money } from "@/components/shared/Money";
import { FORMATS, PLATFORMS } from "@/components/creator/common";
import { Button } from "@/components/ui/button";
import { Card } from "@/components/ui/card";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { useI18n } from "@/i18n/I18nProvider";
import { formatIqd } from "@/lib/money";
import {
  getDataSource,
  isDataError,
  type ContractTerms,
  type DealDetail,
  type DeliverableType,
  type PaymentTrigger,
  type Platform,
  type TermsInput,
  type UsageRights,
} from "@/lib/data";
import { useAction } from "@/lib/data/hooks";
import { cn } from "@/lib/utils";
import { digitsOnly, groupDigits, partyNames, useDealFormat } from "./format";
import { Dialog, ErrorNote } from "./parts";
import { useChangeText, useEditorName } from "./TermsSide";

const RIGHTS: UsageRights[] = ["organic_repost_3m", "paid_ads_3m", "creator_only"];
const REVISIONS = [0, 1, 2, 3, 4, 5];

interface DraftDeliverable {
  key: number;
  title: string;
  type: DeliverableType;
  platform: Platform;
  dueDate: string;
}
interface DraftPayment {
  key: number;
  trigger: PaymentTrigger;
  /** Digits only. */
  amount: string;
  dueDate: string;
}
interface Draft {
  deliverables: DraftDeliverable[];
  /** Digits only. */
  price: string;
  revisions: number;
  usageRights: UsageRights;
  payments: DraftPayment[];
}

function draftOf(terms: ContractTerms): Draft {
  return {
    deliverables: terms.deliverables.map((d, key) => ({ key, title: d.title, type: d.type, platform: d.platform, dueDate: d.dueDate })),
    price: String(terms.price),
    revisions: terms.revisions,
    usageRights: terms.usageRights,
    payments: terms.payments.map((p, key) => ({ key, trigger: p.trigger, amount: String(p.amount), dueDate: p.dueDate })),
  };
}

function inputOf(draft: Draft): TermsInput {
  return {
    deliverables: draft.deliverables.map((d) => ({ title: d.title.trim(), type: d.type, platform: d.platform, dueDate: d.dueDate })),
    price: Number(draft.price || 0),
    revisions: draft.revisions,
    usageRights: draft.usageRights,
    payments: draft.payments.map((p) => ({ trigger: p.trigger, amount: Number(p.amount || 0), dueDate: p.dueDate })),
  };
}

/** The draft terms while negotiating: edit and save a new version, accept the current one, or cancel. */
export function TermsEditor({
  deal,
  reload,
  notify,
  onStale,
  onFresh,
}: {
  deal: DealDetail;
  reload: () => Promise<void>;
  notify: (message: string) => void;
  /** A newer version exists than the one on screen: load it and say so. */
  onStale: () => Promise<void>;
  onFresh: () => void;
}) {
  const { t, locale } = useI18n();
  const ds = getDataSource();
  const format = useDealFormat();
  const changeText = useChangeText();
  const editorName = useEditorName(deal);
  const names = partyNames(deal, locale);
  const { terms } = deal;
  const dealId = deal.deal.id;

  const [draft, setDraft] = useState<Draft>(() => draftOf(terms));
  const [showProblems, setShowProblems] = useState(false);
  const [cancelOpen, setCancelOpen] = useState(false);
  const nextKey = useRef(1000);

  const stale = async <T,>(work: () => Promise<T>): Promise<T | undefined> => {
    try {
      return await work();
    } catch (reason) {
      if (isDataError(reason) && reason.code === "stale_version") {
        await onStale();
        return undefined;
      }
      throw reason;
    }
  };
  const save = useAction((input: TermsInput) => stale(() => ds.deals.editTerms(dealId, input)));
  const accept = useAction(() => stale(() => ds.deals.acceptTerms(dealId, terms.version)));
  const cancel = useAction(() => ds.deals.cancel(dealId));
  const busy = save.pending || accept.pending || cancel.pending;

  const input = inputOf(draft);
  const dirty = JSON.stringify(input) !== JSON.stringify(inputOf(draftOf(terms)));
  const scheduled = input.payments.reduce((sum, payment) => sum + payment.amount, 0);
  const difference = scheduled - input.price;
  const titleMissing = (d: DraftDeliverable) => !d.title.trim();
  const invalid =
    input.price <= 0 ||
    draft.deliverables.some((d) => titleMissing(d) || !d.dueDate) ||
    draft.payments.some((p) => Number(p.amount || 0) <= 0 || !p.dueDate);

  const version = format.count(terms.version);
  const nextVersion = format.count(terms.version + 1);
  const previousVersion = format.count(terms.version - 1);
  const other = deal.viewerParty === "brand" ? names.creator : names.brand;
  const iAccepted = deal.viewerParty === "brand" ? !!terms.acceptedByBrandAt : !!terms.acceptedByCreatorAt;
  const editedByOther = terms.editedBy !== "system" && terms.editedBy !== deal.viewerParty;

  const changeOf = (field: "price" | "revisions" | "usageRights" | "deliverables" | "payments") =>
    terms.changes.find((change) => change.field === field);
  const dueChangeOf = (title: string) =>
    terms.changes.find((change) => change.field === "deliverableDueDate" && change.subject === title);
  const was = (text: string) => (
    <span className="block text-sm font-normal text-accent">{t("dealsTerms.wasInVersion", { value: text, version: previousVersion })}</span>
  );

  const update = (patch: Partial<Draft>) => {
    setDraft((current) => ({ ...current, ...patch }));
    save.clearError();
    accept.clearError();
  };
  const updateDeliverable = (key: number, patch: Partial<DraftDeliverable>) =>
    update({ deliverables: draft.deliverables.map((d) => (d.key === key ? { ...d, ...patch } : d)) });
  const updatePayment = (key: number, patch: Partial<DraftPayment>) =>
    update({ payments: draft.payments.map((p) => (p.key === key ? { ...p, ...patch } : p)) });
  const addDeliverable = () => {
    const last = draft.deliverables[draft.deliverables.length - 1];
    const platform = last?.platform ?? "instagram";
    update({
      deliverables: [
        ...draft.deliverables,
        { key: nextKey.current++, title: "", type: FORMATS[platform].includes("post") ? "post" : FORMATS[platform][0], platform, dueDate: last?.dueDate ?? format.today },
      ],
    });
  };

  const onSave = async () => {
    onFresh();
    if (invalid) {
      setShowProblems(true);
      return;
    }
    const saved = await save.run(input);
    if (saved) {
      notify(t("dealsTerms.savedToast", { version: format.count(saved.version), name: other }));
      await reload();
    }
  };
  const onAccept = async () => {
    onFresh();
    const result = await accept.run();
    if (result) {
      notify(result.deal.state === "negotiating" ? t("dealsTerms.acceptedToast", { version, name: other }) : t("dealsTerms.lockedToast"));
      await reload();
    }
  };
  const onCancel = async () => {
    const result = await cancel.run();
    if (result) {
      setCancelOpen(false);
      notify(t("dealsTerms.cancelledToast"));
      await reload();
    }
  };

  return (
    <>
      <div role="status" className="alert alert-info alert-soft">
        <FileIcon className="flex-none" />
        <span>
          {terms.editedBy === "system" ? (
            <strong>{t("dealsTerms.alertFromApplication")}</strong>
          ) : editedByOther ? (
            <>
              <strong>{t("dealsTerms.alertChangedBy", { name: editorName(terms), date: format.day(terms.createdAt) })}</strong>{" "}
              {terms.changes.length > 0 && t("dealsTerms.alertWhatChanged", { changes: terms.changes.map(changeText).join(t("dealsTerms.listSeparator")) })}
            </>
          ) : (
            <strong>{t("dealsTerms.alertChangedByYou", { version, date: format.day(terms.createdAt), name: other })}</strong>
          )}{" "}
          {t("dealsTerms.alertBothMustAccept")}
        </span>
      </div>

      <Card className="sm:p-7">
        <form
          className="flex flex-col gap-5"
          noValidate
          onSubmit={(event) => {
            event.preventDefault();
            void onSave();
          }}
        >
          <div className="flex flex-wrap items-baseline justify-between gap-2">
            <h2 className="text-xl font-semibold">{t("dealsTerms.draftTitle", { version })}</h2>
            <span className="text-sm text-base-content/70">
              {t("dealsTerms.editedBy", { name: editorName(terms), date: format.dayTime(terms.createdAt) })}
            </span>
          </div>

          <div className="flex flex-col gap-3">
            <h3 className="text-sm font-medium">{t("dealsTerms.deliverables")}</h3>
            <div aria-hidden="true" className="hidden grid-cols-[minmax(0,2.2fr)_minmax(0,1fr)_minmax(0,1.2fr)_minmax(0,1.3fr)_5.5rem] gap-2 text-sm font-semibold text-base-content/70 lg:grid">
              <span>{t("dealsTerms.colDeliverable")}</span>
              <span>{t("dealsTerms.colType")}</span>
              <span>{t("dealsTerms.colPlatform")}</span>
              <span>{t("dealsTerms.colDue")}</span>
              <span />
            </div>
            {draft.deliverables.map((deliverable, index) => {
              const n = format.count(index + 1);
              const dueChange = dueChangeOf(deliverable.title);
              return (
                <fieldset
                  key={deliverable.key}
                  className="grid grid-cols-2 gap-2 rounded-box border border-base-300 p-3 lg:grid-cols-[minmax(0,2.2fr)_minmax(0,1fr)_minmax(0,1.2fr)_minmax(0,1.3fr)_5.5rem] lg:items-start lg:border-0 lg:p-0"
                >
                  <legend className="sr-only">{t("dealsTerms.deliverableN", { n })}</legend>
                  <Input
                    className="col-span-2 lg:col-span-1"
                    type="text"
                    value={deliverable.title}
                    placeholder={t("dealsTerms.deliverablePlaceholder")}
                    aria-label={t("dealsTerms.deliverableTitleLabel", { n })}
                    aria-invalid={showProblems && titleMissing(deliverable)}
                    onChange={(event) => updateDeliverable(deliverable.key, { title: event.target.value })}
                  />
                  <select
                    className="select h-11 w-full"
                    value={deliverable.type}
                    aria-label={t("dealsTerms.deliverableTypeLabel", { n })}
                    onChange={(event) => updateDeliverable(deliverable.key, { type: event.target.value as DeliverableType })}
                  >
                    {FORMATS[deliverable.platform].map((type) => (
                      <option key={type} value={type}>
                        {t(`dealsCommon.type_${type}`)}
                      </option>
                    ))}
                  </select>
                  <select
                    className="select h-11 w-full"
                    value={deliverable.platform}
                    aria-label={t("dealsTerms.deliverablePlatformLabel", { n })}
                    onChange={(event) => {
                      const platform = event.target.value as Platform;
                      const type = FORMATS[platform].includes(deliverable.type) ? deliverable.type : FORMATS[platform][0];
                      updateDeliverable(deliverable.key, { platform, type });
                    }}
                  >
                    {PLATFORMS.map((platform) => (
                      <option key={platform} value={platform}>
                        {t(`dealsCommon.platform_${platform}`)}
                      </option>
                    ))}
                  </select>
                  <div className="col-span-2 sm:col-span-1">
                    <Input
                      type="date"
                      className={cn(dueChange && "input-warning")}
                      value={deliverable.dueDate}
                      aria-label={t("dealsTerms.deliverableDueLabel", { n })}
                      aria-invalid={showProblems && !deliverable.dueDate}
                      onChange={(event) => updateDeliverable(deliverable.key, { dueDate: event.target.value })}
                    />
                    {dueChange && was(format.day(String(dueChange.from)))}
                  </div>
                  <Button
                    variant="ghost"
                    className="col-span-2 sm:col-span-1 sm:justify-self-end lg:justify-self-stretch"
                    disabled={draft.deliverables.length <= 1}
                    aria-label={t("dealsTerms.removeDeliverableN", { n })}
                    onClick={() => update({ deliverables: draft.deliverables.filter((d) => d.key !== deliverable.key) })}
                  >
                    {t("dealsTerms.remove")}
                  </Button>
                </fieldset>
              );
            })}
            {changeOf("deliverables") && <p className="text-sm text-accent">{changeText(changeOf("deliverables")!)}</p>}
            <div>
              <Button variant="outline" size="sm" onClick={addDeliverable}>
                <span aria-hidden="true">+</span> {t("dealsTerms.addDeliverable")}
              </Button>
            </div>
          </div>

          <div className="grid gap-4 sm:grid-cols-2">
            <div className="space-y-2">
              <Label htmlFor="terms-price">{t("dealsTerms.totalPriceIqd")}</Label>
              <Input
                id="terms-price"
                type="text"
                inputMode="numeric"
                dir="ltr"
                className={cn("tabular-nums", changeOf("price") && "input-warning")}
                value={groupDigits(draft.price)}
                aria-invalid={showProblems && input.price <= 0}
                onChange={(event) => update({ price: digitsOnly(event.target.value) })}
              />
              {changeOf("price") && was(formatIqd(Number(changeOf("price")!.from), locale))}
            </div>
            <div className="space-y-2">
              <Label htmlFor="terms-revisions">{t("dealsTerms.revisions")}</Label>
              <select
                id="terms-revisions"
                className={cn("select h-11 w-full", changeOf("revisions") && "select-warning")}
                value={draft.revisions}
                onChange={(event) => update({ revisions: Number(event.target.value) })}
              >
                {REVISIONS.map((count) => (
                  <option key={count} value={count}>
                    {format.count(count)}
                  </option>
                ))}
              </select>
              {changeOf("revisions") && was(format.count(Number(changeOf("revisions")!.from)))}
            </div>
          </div>

          <div className="space-y-2">
            <Label htmlFor="terms-rights">{t("dealsTerms.usageRights")}</Label>
            <select
              id="terms-rights"
              className={cn("select h-11 w-full", changeOf("usageRights") && "select-warning")}
              value={draft.usageRights}
              onChange={(event) => update({ usageRights: event.target.value as UsageRights })}
            >
              {RIGHTS.map((rights) => (
                <option key={rights} value={rights}>
                  {t(`dealsTerms.rights_${rights}`)}
                </option>
              ))}
            </select>
            {changeOf("usageRights") && was(t(`dealsTerms.rights_${changeOf("usageRights")!.from as UsageRights}`))}
          </div>

          <fieldset className="flex flex-col gap-2.5">
            <legend className="mb-2 text-sm font-medium">{t("dealsTerms.paymentSchedule")}</legend>
            {draft.payments.map((payment, index) => {
              const n = format.count(index + 1);
              return (
                <div key={payment.key} className="flex flex-wrap items-center gap-2">
                  <Input
                    type="text"
                    inputMode="numeric"
                    dir="ltr"
                    className={cn("flex-[1_1_160px] tabular-nums", changeOf("payments") && "input-warning")}
                    value={groupDigits(payment.amount)}
                    aria-label={t("dealsTerms.paymentAmountLabel", { n })}
                    aria-invalid={(showProblems && Number(payment.amount || 0) <= 0) || difference !== 0}
                    onChange={(event) => updatePayment(payment.key, { amount: digitsOnly(event.target.value) })}
                  />
                  <Input
                    type="date"
                    className={cn("flex-[1_1_160px]", changeOf("payments") && "input-warning")}
                    value={payment.dueDate}
                    aria-label={t("dealsTerms.paymentDueLabel", { n })}
                    aria-invalid={showProblems && !payment.dueDate}
                    onChange={(event) => updatePayment(payment.key, { dueDate: event.target.value })}
                  />
                  <span className="flex-[1_1_160px] text-sm text-base-content/70">
                    {t("dealsTerms.paymentN", { n })} · {t(`dealsCommon.trigger_${payment.trigger}`)}
                  </span>
                </div>
              );
            })}
            {changeOf("payments") && <p className="text-sm text-accent">{t("dealsTerms.paymentsChangedNote", { version })}</p>}
            <p role="status" className={cn("text-sm", difference === 0 ? "text-success" : "font-medium text-error")}>
              {difference === 0 ? (
                <>
                  {t("dealsTerms.paymentsAddUp")} <Money amount={scheduled} />
                </>
              ) : (
                <>
                  {t("dealsTerms.paymentsAddUpTo")} <Money amount={scheduled} />
                  {": "}
                  {difference < 0 ? t("dealsTerms.paymentsUnder") : t("dealsTerms.paymentsOver")} <Money amount={Math.abs(difference)} />
                </>
              )}
            </p>
          </fieldset>

          {showProblems && invalid && (
            <p role="alert" className="text-sm text-error">
              {t("dealsTerms.fillAllFields")}
            </p>
          )}
          <ErrorNote error={save.error ?? accept.error} />
          {dirty && deal.can.acceptTerms && <p className="text-sm text-base-content/70">{t("dealsTerms.unsavedHint", { version, nextVersion })}</p>}
          {iAccepted && !dirty && (
            <p role="status" className="text-sm text-base-content/70">
              {t("dealsTerms.youAccepted", { version, name: other })}
            </p>
          )}

          <div className="flex flex-wrap items-center justify-between gap-3">
            <div className="flex flex-wrap gap-2">
              {deal.can.cancel && (
                <Button variant="ghost" disabled={busy} onClick={() => setCancelOpen(true)}>
                  {t("dealsTerms.cancelDeal")}
                </Button>
              )}
              {dirty && (
                <Button variant="ghost" disabled={busy} onClick={() => { setDraft(draftOf(terms)); setShowProblems(false); save.clearError(); }}>
                  {t("dealsTerms.discardChanges")}
                </Button>
              )}
            </div>
            <div className="flex flex-wrap gap-2">
              <Button type="submit" variant="outline" disabled={!dirty || busy}>
                {t("dealsTerms.saveAsVersion", { version: nextVersion })}
              </Button>
              {deal.can.acceptTerms && (
                <Button disabled={dirty || busy} onClick={onAccept}>
                  {t("dealsTerms.acceptVersion", { version })}
                </Button>
              )}
            </div>
          </div>
          <p className="text-sm text-base-content/70">{t("dealsTerms.lockExplained")}</p>
        </form>
      </Card>

      <Dialog open={cancelOpen} onClose={() => setCancelOpen(false)} title={t("dealsTerms.cancelTitle")}>
        <p className="text-base-content/70">{t("dealsTerms.cancelText", { name: other })}</p>
        <ErrorNote error={cancel.error} />
        <div className="modal-action mt-0">
          <Button variant="ghost" onClick={() => setCancelOpen(false)}>
            {t("dealsTerms.keepDeal")}
          </Button>
          <Button variant="danger" disabled={cancel.pending} onClick={onCancel}>
            {t("dealsTerms.cancelConfirm")}
          </Button>
        </div>
      </Dialog>
    </>
  );
}
