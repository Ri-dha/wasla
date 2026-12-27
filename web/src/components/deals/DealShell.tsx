"use client";

import Link from "next/link";
import { useState, type ReactNode } from "react";
import { PageContainer } from "@/components/layout/PageContainer";
import { PageHeader } from "@/components/layout/PageHeader";
import { CheckIcon, ShieldIcon, WarningIcon } from "@/components/shared/icons";
import { InitialsAvatar } from "@/components/shared/InitialsAvatar";
import { Money } from "@/components/shared/Money";
import { StatusBadge } from "@/components/shared/StatusBadge";
import { Button, buttonVariants } from "@/components/ui/button";
import { Label } from "@/components/ui/label";
import { useI18n } from "@/i18n/I18nProvider";
import { getDataSource, textOf, type DealDetail } from "@/lib/data";
import { useAction, useData } from "@/lib/data/hooks";
import { routes } from "@/lib/routes";
import { cn } from "@/lib/utils";
import { partyNames, useDealFormat } from "./format";
import { Dialog, ErrorNote, useToast } from "./parts";

export type DealTabId = "terms" | "work" | "messages";

export interface DealContext {
  deal: DealDetail;
  /** Loads the deal again after a change. */
  reload: () => Promise<void>;
  /** Shows a short "done" message. */
  notify: (message: string) => void;
}

/**
 * The frame the three deal pages share: breadcrumbs, both parties, state, the dispute button, the
 * tab bar and the banners for cancelled, disputed and completed deals. It loads the deal and hands
 * it to the page body.
 */
export function DealShell({
  dealId,
  active,
  children,
}: {
  dealId: string;
  active: DealTabId;
  children: (context: DealContext) => ReactNode;
}) {
  const { t, tError, locale } = useI18n();
  const ds = getDataSource();
  const { data: deal, loading, error, reload } = useData(`deal:${dealId}`, () => ds.deals.get(dealId), [dealId]);
  const { toast, show } = useToast();
  const [disputeOpen, setDisputeOpen] = useState(false);
  const withdraw = useAction(() => ds.deals.withdrawDispute(dealId));
  const format = useDealFormat();

  if (!deal) {
    return (
      <PageContainer>
        {loading ? (
          <div role="status" aria-label={t("common.loading")} className="flex flex-col gap-6">
            <div className="skeleton h-5 w-48" />
            <div className="skeleton h-10 w-full max-w-xl" />
            <div className="skeleton h-11 w-full max-w-md" />
            <div className="skeleton h-72 w-full" />
          </div>
        ) : (
          <>
            <PageHeader title={t("pages.deals")} />
            <div role="alert" className="alert alert-error alert-soft">
              <WarningIcon className="flex-none" />
              <span>{tError(error?.code)}</span>
            </div>
            <div>
              <Link href={routes.deals(locale)} className={buttonVariants({ variant: "outline" })}>
                {t("dealsCommon.backToDeals")}
              </Link>
            </div>
          </>
        )}
      </PageContainer>
    );
  }

  const names = partyNames(deal, locale);
  const campaignTitle = textOf(deal.campaign, "title", locale);
  const isAdmin = deal.viewerParty === null;
  const { state, startedAt, createdAt, dispute, cancelledAt, completedAt } = deal.deal;
  const tabs: { id: DealTabId; href: string; label: string }[] = [
    { id: "terms", href: routes.deal(locale, deal.deal.id), label: t("dealsCommon.tabTerms") },
    { id: "work", href: routes.dealWork(locale, deal.deal.id), label: t("dealsCommon.tabWork") },
    { id: "messages", href: routes.dealMessages(locale, deal.deal.id), label: t("dealsCommon.tabMessages") },
  ];

  return (
    <PageContainer>
      <PageHeader
        breadcrumbs={[
          { label: t("pages.deals"), href: isAdmin ? routes.adminDeals(locale) : routes.deals(locale) },
          { label: campaignTitle },
        ]}
        title={
          <span className="flex flex-wrap items-center gap-x-3 gap-y-2">
            <InitialsAvatar name={names.brand} shape="brand" />
            <span>{t("dealsCommon.partiesTitle", { brand: names.brand, creator: names.creator })}</span>
            <StatusBadge kind="deal" state={state} className="font-normal tracking-normal" />
          </span>
        }
        description={
          <>
            {campaignTitle} · {t("dealsCommon.total")} <Money amount={deal.deal.totalPrice} /> ·{" "}
            {startedAt
              ? t("dealsCommon.startedOn", { date: format.day(startedAt) })
              : t("dealsCommon.createdOn", { date: format.day(createdAt) })}
          </>
        }
        actions={
          deal.can.raiseDispute && (
            <Button variant="ghost" size="sm" onClick={() => setDisputeOpen(true)}>
              <WarningIcon width={16} height={16} />
              {t("dealsCommon.raiseDispute")}
            </Button>
          )
        }
      />

      <nav aria-label={t("dealsCommon.tabsLabel")} className="tabs tabs-border flex-nowrap overflow-x-auto whitespace-nowrap">
        {tabs.map((tab) => (
          <Link
            key={tab.id}
            href={tab.href}
            aria-current={tab.id === active ? "page" : undefined}
            className={cn("tab min-h-11", tab.id === active && "tab-active font-semibold")}
          >
            {tab.label}
            {tab.id === "messages" && active !== "messages" && deal.unreadMessages > 0 && (
              <span className="badge badge-primary badge-sm ms-2 tabular-nums" aria-label={t("dealsCommon.unreadMessages", { count: format.count(deal.unreadMessages) })}>
                {format.count(deal.unreadMessages)}
              </span>
            )}
          </Link>
        ))}
      </nav>

      {isAdmin && (
        <div role="note" className="alert alert-soft text-sm">
          <ShieldIcon className="flex-none" />
          <span>{t("dealsCommon.adminReadOnly")}</span>
        </div>
      )}
      {state === "cancelled" && (
        <div role="status" className="alert alert-warning alert-soft text-base-content">
          <WarningIcon className="flex-none" />
          <span>
            <strong>
              {cancelledAt
                ? t("dealsCommon.cancelledBannerOn", { date: format.day(cancelledAt) })
                : t("dealsCommon.cancelledBanner")}
            </strong>{" "}
            {t("dealsCommon.cancelledBannerText")}
          </span>
        </div>
      )}
      {state === "disputed" && dispute && (
        <div role="status" className="alert alert-error alert-soft">
          <WarningIcon className="flex-none" />
          <span>
            <strong>
              {t("dealsCommon.disputedBanner", {
                name: dispute.raisedBy === "brand" ? names.brand : names.creator,
                date: format.day(dispute.raisedAt),
              })}
            </strong>{" "}
            {t("dealsCommon.disputedBannerText")}
            <span className="mt-1 block">
              {t("dealsCommon.disputeReason")} <bdi>{dispute.reason}</bdi>
            </span>
            {withdraw.error && <span className="mt-1 block font-medium">{tError(withdraw.error.code)}</span>}
          </span>
          {deal.can.withdrawDispute && (
            <Button
              variant="outline"
              size="sm"
              disabled={withdraw.pending}
              onClick={async () => {
                if (await withdraw.run()) {
                  show(t("dealsCommon.disputeWithdrawn"));
                  await reload();
                }
              }}
            >
              {t("dealsCommon.withdrawDispute")}
            </Button>
          )}
        </div>
      )}
      {state !== "disputed" && dispute?.settledAt && dispute.outcome && (
        <div role="status" className="alert alert-info alert-soft">
          <ShieldIcon className="flex-none" />
          <span>
            <strong>
              {t(`dealsCommon.settled_${dispute.outcome}`, { date: format.day(dispute.settledAt) })}
            </strong>
            {dispute.adminNote && (
              <span className="mt-1 block">
                {t("dealsCommon.adminNote")} <bdi>{dispute.adminNote}</bdi>
              </span>
            )}
          </span>
        </div>
      )}
      {state === "completed" && (
        <div role="status" className="alert alert-success alert-soft">
          <CheckIcon className="flex-none" />
          <span>
            <strong>
              {completedAt
                ? t("dealsCommon.completedBannerOn", { date: format.day(completedAt) })
                : t("dealsCommon.completedBanner")}
            </strong>{" "}
            {t("dealsCommon.completedBannerText")}
          </span>
        </div>
      )}

      {children({ deal, reload, notify: show })}

      <DisputeDialog
        open={disputeOpen}
        dealId={deal.deal.id}
        onClose={() => setDisputeOpen(false)}
        onRaised={async () => {
          setDisputeOpen(false);
          show(t("dealsCommon.disputeRaised"));
          await reload();
        }}
      />
      {toast}
    </PageContainer>
  );
}

function DisputeDialog({
  open,
  dealId,
  onClose,
  onRaised,
}: {
  open: boolean;
  dealId: string;
  onClose: () => void;
  onRaised: () => void;
}) {
  const { t } = useI18n();
  return (
    <Dialog open={open} onClose={onClose} title={t("dealsCommon.disputeTitle")}>
      <DisputeForm dealId={dealId} onClose={onClose} onRaised={onRaised} />
    </Dialog>
  );
}

/** The API's limits on a dispute's reason. */
const MIN_REASON = 20;
const MAX_REASON = 1000;

function DisputeForm({ dealId, onClose, onRaised }: { dealId: string; onClose: () => void; onRaised: () => void }) {
  const { t } = useI18n();
  const ds = getDataSource();
  const [reason, setReason] = useState("");
  const [missing, setMissing] = useState(false);
  const raise = useAction((text: string) => ds.deals.raiseDispute(dealId, text));
  const tooShort = reason.trim().length < MIN_REASON;
  return (
    <form
      className="flex flex-col gap-4"
      onSubmit={async (event) => {
        event.preventDefault();
        if (tooShort) {
          setMissing(true);
          return;
        }
        if (await raise.run(reason.trim())) onRaised();
      }}
    >
      <p className="text-base-content/70">{t("dealsCommon.disputeText")}</p>
      <div className="space-y-2">
        <Label htmlFor="dispute-reason">{t("dealsCommon.disputeReasonLabel")}</Label>
        <textarea
          id="dispute-reason"
          className="textarea w-full aria-invalid:textarea-error"
          rows={4}
          maxLength={MAX_REASON}
          value={reason}
          aria-invalid={missing && tooShort}
          onChange={(event) => setReason(event.target.value)}
        />
        {missing && tooShort && (
          <p role="alert" className="text-sm text-error">
            {t("dealsCommon.disputeReasonMissing")}
          </p>
        )}
      </div>
      <ErrorNote error={raise.error} />
      <div className="modal-action mt-0">
        <Button variant="ghost" onClick={onClose}>
          {t("dealsCommon.notNow")}
        </Button>
        <Button type="submit" variant="danger" disabled={raise.pending}>
          {t("dealsCommon.raiseDispute")}
        </Button>
      </div>
    </form>
  );
}
