"use client";

import Link from "next/link";
import { useId, useState, type FormEvent, type ReactNode } from "react";
import { Money } from "@/components/shared/Money";
import { StatusBadge } from "@/components/shared/StatusBadge";
import { Button, buttonVariants } from "@/components/ui/button";
import { Card } from "@/components/ui/card";
import { Label } from "@/components/ui/label";
import { useI18n, type I18nKey } from "@/i18n/I18nProvider";
import { useAuth } from "@/lib/auth/AuthProvider";
import { formatIqd } from "@/lib/money";
import { getDataSource, textOf, type Application, type CampaignDetail, type DataErrorCode } from "@/lib/data";
import { useAction } from "@/lib/data/hooks";
import { routes } from "@/lib/routes";
import { AmountInput, Avatar, Dialog, ErrorNotice, Notice, formatKey, platformKey, useFormat } from "./common";
import { InvitationAccept } from "./InvitationAccept";

const PITCH_MAX = 1000;
const GATES: DataErrorCode[] = ["email_unverified", "review_pending", "review_rejected"];
type Done = "sent" | "withdrawn" | "declined" | "accepted";

/** The side panel of a campaign: the apply form, or where the creator's application or invitation stands. */
export function CampaignApplyPanel({ detail, reload }: { detail: CampaignDetail; reload: () => Promise<void> }) {
  const { t } = useI18n();
  const [done, setDone] = useState<Done | null>(null);
  const [applyingAgain, setApplyingAgain] = useState(false);
  const { myApplication: application, applyAs } = detail;
  if (!applyAs) return null;

  const finish = async (what: Done) => {
    await reload();
    setApplyingAgain(false);
    setDone(what);
  };
  const notice = done && <Notice>{t(`creatorCampaign.done_${done}`)}</Notice>;
  const gate = applyAs.blockedBy && GATES.includes(applyAs.blockedBy) ? applyAs.blockedBy : null;

  if (!application) {
    return applyAs.blockedBy ? (
      <BlockedPanel detail={detail} code={applyAs.blockedBy} notice={notice} />
    ) : (
      <ApplyForm detail={detail} onSent={() => finish("sent")} />
    );
  }
  if (application.state === "invited") {
    return <InvitedPanel detail={detail} application={application} gate={gate} onDeclined={() => finish("declined")} onAccepted={() => finish("accepted")} />;
  }
  // A withdrawn application may be sent again, and a declined invitation applied over, while the campaign still takes applications.
  const canApplyAgain = (application.state === "withdrawn" || application.state === "declined") && !applyAs.blockedBy;
  if (canApplyAgain && applyingAgain) return <ApplyForm detail={detail} again={application.state === "withdrawn"} onSent={() => finish("sent")} />;
  return (
    <ApplicationPanel
      detail={detail}
      application={application}
      notice={notice}
      onWithdrawn={() => finish("withdrawn")}
      onApplyAgain={
        canApplyAgain
          ? () => {
              setDone(null);
              setApplyingAgain(true);
            }
          : undefined
      }
    />
  );
}

function Panel({ title, children }: { title: string; children: ReactNode }) {
  return (
    <Card className="gap-4">
      <h2 className="text-xl font-semibold">{title}</h2>
      {children}
    </Card>
  );
}

/** "Applying as Ali Eats", with the stats the brand will see. */
function ApplyingAs({ detail }: { detail: CampaignDetail }) {
  const { t, locale } = useI18n();
  const format = useFormat();
  const applyAs = detail.applyAs!;
  const name = textOf(applyAs.creator, "displayName", locale);
  return (
    <div className="flex items-start gap-3 rounded-box bg-base-200 p-3">
      <Avatar name={name} image={applyAs.creator.photo} />
      <div className="min-w-0 text-sm">
        <div className="flex flex-wrap items-center gap-x-2 gap-y-1 font-semibold">
          {t("creatorCampaign.applyingAs", { name })}
          <StatusBadge kind="verification" state={applyAs.creator.verified ? "verified" : "unverified"} size="sm" />
        </div>
        {applyAs.stats.length === 0 ? (
          <p className="text-base-content/70">
            {t("creatorCampaign.noStats")}{" "}
            <Link href={`${routes.profile(locale)}#platforms`} className="link">
              {t("creatorCampaign.connectPlatform")}
            </Link>
          </p>
        ) : (
          applyAs.stats.map((stat) => (
            <p key={stat.platform} className="text-base-content/70">
              {t("creatorCampaign.statsLine", {
                platform: t(platformKey(stat.platform)),
                followers: format.number(stat.followers),
                engagement: format.percent(stat.engagementRate),
              })}
            </p>
          ))
        )}
      </div>
    </div>
  );
}

function ApplyForm({ detail, again = false, onSent }: { detail: CampaignDetail; again?: boolean; onSent: () => Promise<void> }) {
  const { t, locale } = useI18n();
  const format = useFormat();
  const ds = getDataSource();
  const id = useId();
  const { campaign } = detail;
  const suggested = detail.applyAs!.suggestedRate;
  const [pitch, setPitch] = useState("");
  const [price, setPrice] = useState<number | null>(suggested?.price ?? campaign.budgetMin);
  const [checked, setChecked] = useState(false);

  const apply = useAction(async (input: { pitch: string; proposedPrice: number }) => {
    await ds.applications.apply(campaign.id, input);
    await onSent();
  });
  const refused = apply.error?.code === "validation" ? apply.error.details.field : undefined;
  const pitchMissing = !pitch.trim();
  const priceMissing = !price || price <= 0;
  const { budgetMin, budgetMax } = campaign;
  const outsideBudget = !priceMissing && budgetMin !== null && budgetMax !== null && (price < budgetMin || price > budgetMax);

  const submit = (event: FormEvent) => {
    event.preventDefault();
    setChecked(true);
    if (pitchMissing || priceMissing) return;
    void apply.run({ pitch, proposedPrice: price });
  };

  return (
    <Card>
      <form onSubmit={submit} noValidate className="flex flex-col gap-4">
        <h2 className="text-xl font-semibold">{t(again ? "creatorCampaign.applyAgainTitle" : "creatorCampaign.applyTitle")}</h2>
        <ApplyingAs detail={detail} />

        <div className="space-y-2">
          <Label htmlFor={`${id}-pitch`}>{t("creatorCampaign.pitchLabel")}</Label>
          <textarea
            id={`${id}-pitch`}
            className="textarea w-full aria-invalid:textarea-error"
            rows={6}
            dir="auto"
            maxLength={PITCH_MAX}
            placeholder={t("creatorCampaign.pitchPlaceholder")}
            value={pitch}
            aria-invalid={(checked && pitchMissing) || refused === "pitch"}
            aria-describedby={`${id}-pitch-count`}
            onChange={(event) => setPitch(event.target.value)}
          />
          <p id={`${id}-pitch-count`} className="flex flex-wrap justify-between gap-2 text-sm text-base-content/70">
            <span>{t("creatorCampaign.pitchHint", { max: format.number(PITCH_MAX) })}</span>
            <span className="tabular-nums">{t("creatorCommon.charCount", { count: format.number(pitch.length), max: format.number(PITCH_MAX) })}</span>
          </p>
          {((checked && pitchMissing) || refused === "pitch") && <p className="text-sm text-error">{t("creatorCampaign.pitchRequired")}</p>}
        </div>

        <div className="space-y-2">
          <Label htmlFor={`${id}-price`}>{t("creatorCampaign.priceLabel")}</Label>
          <AmountInput
            id={`${id}-price`}
            value={price}
            onChange={setPrice}
            aria-invalid={(checked && priceMissing) || refused === "proposedPrice"}
            aria-describedby={`${id}-price-hint`}
          />
          <p id={`${id}-price-hint`} className="text-sm text-base-content/70">
            {suggested
              ? t("creatorCampaign.rateHint", {
                  platform: t(platformKey(suggested.platform)),
                  format: t(formatKey(suggested.format)),
                  amount: formatIqd(suggested.price, locale),
                })
              : t("creatorCampaign.noRateHint")}
          </p>
          {((checked && priceMissing) || refused === "proposedPrice") && <p className="text-sm text-error">{t("creatorCampaign.priceRequired")}</p>}
          {outsideBudget && (
            <Notice tone="info">{t("creatorCampaign.priceOutsideBudget", { min: formatIqd(budgetMin, locale), max: formatIqd(budgetMax, locale) })}</Notice>
          )}
        </div>

        {apply.error && !refused && <ErrorNotice error={apply.error} />}
        <Button type="submit" block disabled={apply.pending}>
          {apply.pending && <span className="loading loading-spinner loading-xs" />}
          {t("creatorCampaign.send")}
        </Button>
        <p className="text-sm text-base-content/70">{t("creatorCampaign.applyNote")}</p>
      </form>
    </Card>
  );
}

/** Applying is not possible right now: say why, and what the creator can do about it. */
function BlockedPanel({ detail, code, notice }: { detail: CampaignDetail; code: DataErrorCode; notice: ReactNode }) {
  const { t, tError, locale } = useI18n();
  const { resendVerification } = useAuth();
  const format = useFormat();
  const { campaign } = detail;
  const [resent, setResent] = useState<"sent" | "failed" | null>(null);
  const best = detail.applyAs!.stats.reduce((most, stat) => Math.max(most, stat.followers), 0);
  const platforms = campaign.platforms.map((p) => t(platformKey(p))).join(t("creatorCommon.listSeparator"));

  const known: Partial<Record<DataErrorCode, { title: I18nKey; body: string; action: ReactNode }>> = {
    email_unverified: {
      title: "creatorCampaign.blockedEmailTitle",
      body: t("creatorCampaign.blockedEmailBody"),
      action: (
        <Button
          variant="outline"
          onClick={async () => {
            const result = await resendVerification();
            setResent(result.ok ? "sent" : "failed");
          }}
        >
          {t("verify.resend")}
        </Button>
      ),
    },
    review_pending: {
      title: "creatorCampaign.blockedReviewTitle",
      body: t("creatorCampaign.blockedReviewBody"),
      action: (
        <Link href={`${routes.profile(locale)}#document`} className={buttonVariants({ variant: "outline" })}>
          {t("creatorCampaign.blockedReviewAction")}
        </Link>
      ),
    },
    review_rejected: {
      title: "creatorCampaign.blockedRejectedTitle",
      body: t("creatorCampaign.blockedRejectedBody"),
      action: (
        <Link href={`${routes.profile(locale)}#document`} className={buttonVariants({ variant: "outline" })}>
          {t("creatorCommon.bannerRejectedAction")}
        </Link>
      ),
    },
    follower_minimum: {
      title: "creatorCampaign.blockedFollowersTitle",
      body:
        t("creatorCampaign.blockedFollowersBody", { count: format.number(campaign.followerMin), platforms }) +
        " " +
        (best > 0 ? t("creatorCampaign.blockedFollowersHave", { count: format.number(best) }) : t("creatorCampaign.blockedFollowersNone")),
      action: (
        <Link href={`${routes.profile(locale)}#platforms`} className={buttonVariants({ variant: "outline" })}>
          {t("creatorCampaign.blockedFollowersAction")}
        </Link>
      ),
    },
    deadline_passed: {
      title: "creatorCampaign.blockedDeadlineTitle",
      body: campaign.applicationDeadline
        ? t("creatorCampaign.blockedDeadlineBody", { date: format.longDay(campaign.applicationDeadline) })
        : tError("deadline_passed"),
      action: (
        <Link href={routes.campaigns(locale)} className={buttonVariants({ variant: "outline" })}>
          {t("creatorCampaign.browseOthers")}
        </Link>
      ),
    },
    invalid_state: {
      title: "creatorCampaign.blockedClosedTitle",
      body: t("creatorCampaign.blockedClosedBody"),
      action: (
        <Link href={routes.campaigns(locale)} className={buttonVariants({ variant: "outline" })}>
          {t("creatorCampaign.browseOthers")}
        </Link>
      ),
    },
  };
  const reason = known[code];

  return (
    <Panel title={t("creatorCampaign.applyTitle")}>
      {notice}
      <div role="alert" className="alert alert-vertical items-start alert-soft text-start text-base-content alert-warning">
        <div className="flex flex-col gap-1">
          <strong>{reason ? t(reason.title) : t("creatorCampaign.blockedTitle")}</strong>
          <span className="text-sm">{reason ? reason.body : tError(code)}</span>
        </div>
      </div>
      {resent === "sent" && <Notice>{t("verify.resent")}</Notice>}
      {resent === "failed" && <Notice tone="error">{tError(undefined)}</Notice>}
      {reason?.action}
    </Panel>
  );
}

function InvitedPanel({
  detail,
  application,
  gate,
  onDeclined,
  onAccepted,
}: {
  detail: CampaignDetail;
  application: Application;
  gate: DataErrorCode | null;
  onDeclined: () => Promise<void>;
  onAccepted: () => Promise<void>;
}) {
  const { t, tError, locale } = useI18n();
  const ds = getDataSource();
  const { campaign, brand } = detail;
  const [confirming, setConfirming] = useState(false);
  const decline = useAction(async () => {
    await ds.applications.declineInvitation(application.id);
    setConfirming(false);
    await onDeclined();
  });

  return (
    <Panel title={t("creatorCampaign.invitedTitle")}>
      <p>{t("creatorCampaign.invitedBody", { brand: textOf(brand, "name", locale) })}</p>
      <ApplyingAs detail={detail} />
      {gate && (
        <Notice tone="warning">
          {tError(gate)}{" "}
          {gate !== "email_unverified" && (
            <Link href={`${routes.profile(locale)}#document`} className="link">
              {t("creatorCampaign.blockedReviewAction")}
            </Link>
          )}
        </Notice>
      )}
      <InvitationAccept
        applicationId={application.id}
        budgetMin={campaign.budgetMin}
        budgetMax={campaign.budgetMax}
        suggestedPrice={detail.applyAs?.suggestedRate?.price ?? null}
        disabled={gate !== null}
        onAccepted={onAccepted}
        extra={
          <Button variant="ghost" onClick={() => setConfirming(true)}>
            {t("creatorCampaign.decline")}
          </Button>
        }
      />
      <Dialog
        open={confirming}
        onClose={() => setConfirming(false)}
        title={t("creatorCampaign.declineTitle")}
        actions={
          <>
            <Button variant="ghost" onClick={() => setConfirming(false)}>
              {t("creatorCommon.cancel")}
            </Button>
            <Button variant="danger" disabled={decline.pending} onClick={() => void decline.run()}>
              {decline.pending && <span className="loading loading-spinner loading-xs" />}
              {t("creatorCampaign.decline")}
            </Button>
          </>
        }
      >
        <p className="text-sm text-base-content/70">{t("creatorCampaign.declineBody", { brand: textOf(brand, "name", locale) })}</p>
        <ErrorNotice error={decline.error} />
      </Dialog>
    </Panel>
  );
}

/** An application that has been sent: its state, the price and pitch, and what can still be done. */
function ApplicationPanel({
  detail,
  application,
  notice,
  onWithdrawn,
  onApplyAgain,
}: {
  detail: CampaignDetail;
  application: Application;
  notice: ReactNode;
  onWithdrawn: () => Promise<void>;
  onApplyAgain?: () => void;
}) {
  const { t, locale } = useI18n();
  const format = useFormat();
  const ds = getDataSource();
  const [confirming, setConfirming] = useState(false);
  const withdraw = useAction(async () => {
    await ds.applications.withdraw(application.id);
    setConfirming(false);
    await onWithdrawn();
  });
  const state = application.state;
  const canWithdraw = state === "applied" || state === "shortlisted";
  const pitch = textOf(application, "pitch", locale);

  return (
    <Panel title={application.origin === "invitation" ? t("creatorCampaign.invitationTitle") : t("creatorCampaign.applicationTitle")}>
      {notice}
      <div className="flex flex-wrap items-center gap-2">
        <StatusBadge kind="application" state={state} />
        <span className="text-sm text-base-content/70">
          {t(state === "accepted" && !application.dealId ? "creatorCampaign.state_acceptedNoDeal" : `creatorCampaign.state_${state}`, { brand: textOf(detail.brand, "name", locale) })}
        </span>
      </div>
      <dl className="grid grid-cols-2 gap-3 text-sm">
        {application.proposedPrice !== null && (
          <div>
            <dt className="text-base-content/70">{t("creatorCampaign.yourPrice")}</dt>
            <dd className="text-base font-semibold">
              <Money amount={application.proposedPrice} />
            </dd>
          </div>
        )}
        <div>
          <dt className="text-base-content/70">{application.origin === "invitation" ? t("creatorCampaign.invitedOn") : t("creatorCampaign.appliedOn")}</dt>
          <dd className="text-base font-semibold">{format.longDay(application.createdAt)}</dd>
        </div>
      </dl>
      {pitch && (
        <div className="text-sm">
          <h3 className="text-base-content/70">{t("creatorCampaign.pitchLabel")}</h3>
          <p dir="auto" className="whitespace-pre-line">
            {pitch}
          </p>
        </div>
      )}
      {state === "accepted" && application.dealId && (
        <Link href={routes.deal(locale, application.dealId)} className={buttonVariants({ block: true })}>
          {t("creatorCommon.openDeal")}
        </Link>
      )}
      {canWithdraw && (
        <Button variant="outline" block onClick={() => setConfirming(true)}>
          {t("creatorCommon.withdraw")}
        </Button>
      )}
      {onApplyAgain && (
        <>
          <p className="text-sm text-base-content/70">{t(state === "declined" ? "creatorCampaign.declinedCanApply" : "creatorCampaign.withdrawnCanReapply")}</p>
          <Button block onClick={onApplyAgain}>
            {t(state === "declined" ? "creatorCampaign.applyTitle" : "creatorCampaign.applyAgain")}
          </Button>
        </>
      )}
      {!canWithdraw && state !== "accepted" && (
        <Link href={routes.campaigns(locale)} className={buttonVariants({ variant: "outline", block: true })}>
          {t("creatorCampaign.browseOthers")}
        </Link>
      )}
      <WithdrawDialog open={confirming} onClose={() => setConfirming(false)} pending={withdraw.pending} error={withdraw.error} onConfirm={() => void withdraw.run()} />
    </Panel>
  );
}

/** "Withdraw this application?" Shared with the applications page. */
export function WithdrawDialog({
  open,
  onClose,
  onConfirm,
  pending,
  error,
}: {
  open: boolean;
  onClose: () => void;
  onConfirm: () => void;
  pending: boolean;
  error: Parameters<typeof ErrorNotice>[0]["error"];
}) {
  const { t } = useI18n();
  return (
    <Dialog
      open={open}
      onClose={onClose}
      title={t("creatorCommon.withdrawTitle")}
      actions={
        <>
          <Button variant="ghost" onClick={onClose}>
            {t("creatorCommon.cancel")}
          </Button>
          <Button variant="danger" disabled={pending} onClick={onConfirm}>
            {pending && <span className="loading loading-spinner loading-xs" />}
            {t("creatorCommon.withdraw")}
          </Button>
        </>
      }
    >
      <p className="text-sm text-base-content/70">{t("creatorCommon.withdrawBody")}</p>
      <ErrorNotice error={error} />
    </Dialog>
  );
}
