"use client";

import { useRouter } from "next/navigation";
import { useId, useState, type FormEvent, type ReactNode } from "react";
import { Button } from "@/components/ui/button";
import { Label } from "@/components/ui/label";
import { useI18n } from "@/i18n/I18nProvider";
import { getDataSource } from "@/lib/data";
import { useAction } from "@/lib/data/hooks";
import { routes } from "@/lib/routes";
import { AmountInput, BudgetRange, ErrorNotice } from "./common";

/**
 * Accepting an invitation: the creator names a price, and the deal that opens is where they land.
 * While the API has no deals (THE-18) there is none to open and `onAccepted` runs instead.
 * `extra` holds buttons that sit beside "Accept" (Decline, Cancel).
 */
export function InvitationAccept({
  applicationId,
  budgetMin,
  budgetMax,
  suggestedPrice,
  disabled = false,
  extra,
  onAccepted,
}: {
  applicationId: string;
  budgetMin: number | null;
  budgetMax: number | null;
  suggestedPrice: number | null;
  /** The account may not accept yet (email or review). */
  disabled?: boolean;
  extra?: ReactNode;
  onAccepted?: () => void | Promise<void>;
}) {
  const { t, locale } = useI18n();
  const router = useRouter();
  const ds = getDataSource();
  const id = useId();
  const [price, setPrice] = useState<number | null>(suggestedPrice ?? budgetMin);
  const [missing, setMissing] = useState(false);

  const accept = useAction(async (proposedPrice: number) => {
    const { dealId } = await ds.applications.acceptInvitation(applicationId, { proposedPrice });
    if (dealId) router.push(routes.deal(locale, dealId));
    else await onAccepted?.();
  });
  const priceRefused = accept.error?.code === "validation";

  const submit = (event: FormEvent) => {
    event.preventDefault();
    if (!price || price <= 0) return setMissing(true);
    setMissing(false);
    void accept.run(price);
  };

  return (
    <form onSubmit={submit} noValidate className="flex flex-col gap-4">
      <div className="space-y-2">
        <Label htmlFor={id}>{t("creatorCampaign.priceLabel")}</Label>
        <AmountInput id={id} value={price} onChange={setPrice} disabled={disabled || accept.pending} aria-invalid={missing || priceRefused} aria-describedby={`${id}-hint`} />
        <p id={`${id}-hint`} className="text-sm text-base-content/70">
          {t("creatorCampaign.budgetHint")} <BudgetRange min={budgetMin} max={budgetMax} />
        </p>
        {(missing || priceRefused) && <p className="text-sm text-error">{t("creatorCampaign.priceRequired")}</p>}
      </div>
      {accept.error && !priceRefused && <ErrorNotice error={accept.error} />}
      <div className="flex flex-wrap gap-2">
        <Button type="submit" className="grow" disabled={disabled || accept.pending}>
          {accept.pending && <span className="loading loading-spinner loading-xs" />}
          {t("creatorCampaign.acceptInvitation")}
        </Button>
        {extra}
      </div>
      <p className="text-sm text-base-content/70">{t("creatorCampaign.acceptNote")}</p>
    </form>
  );
}
