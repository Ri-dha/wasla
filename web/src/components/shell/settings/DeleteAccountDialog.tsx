"use client";

import Link from "next/link";
import { useId, useState, type FormEvent, type RefObject } from "react";
import { FormError } from "@/components/FormBits";
import { WarningIcon } from "@/components/shared/icons";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { useI18n } from "@/i18n/I18nProvider";
import { useAuth } from "@/lib/auth/AuthProvider";
import { getDataSource } from "@/lib/data";
import { useAction } from "@/lib/data/hooks";
import { routes } from "@/lib/routes";
import { formatCount } from "../time";

/** Delete account: the user types their email to confirm. Active deals block it. */
export function DeleteAccountDialog({ dialogRef, email }: { dialogRef: RefObject<HTMLDialogElement | null>; email: string }) {
  const { t, tError, locale } = useI18n();
  const { logout } = useAuth();
  const ds = getDataSource();
  const id = useId();
  const [typed, setTyped] = useState("");
  const [leaving, setLeaving] = useState(false);
  const remove = useAction(() => ds.settings.deleteAccount().then(() => true));

  const matches = typed.trim().toLowerCase() === email.toLowerCase();
  const [before, after] = t("shellSettings.deleteConfirmLabel").split("{email}");

  async function onSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (!matches) return;
    const done = await remove.run();
    if (!done) return;
    setLeaving(true);
    // The account is gone: end the session and load the home page fresh.
    await logout(routes.home(locale));
  }

  const blockedByDeals = remove.error?.code === "active_deals";
  const dealCount = Number(remove.error?.details.count ?? 0);

  return (
    <dialog
      ref={dialogRef}
      className="modal"
      aria-labelledby={`${id}-title`}
      onClose={() => {
        setTyped("");
        remove.clearError();
      }}
    >
      <div className="modal-box">
        <h2 id={`${id}-title`} className="text-lg font-semibold">
          {t("shellSettings.deleteDialogTitle")}
        </h2>
        <p className="py-3 text-base-content/70">{t("shellSettings.deleteDialogBody")}</p>
        <form onSubmit={onSubmit} className="flex flex-col gap-4" noValidate>
          {blockedByDeals ? (
            <div role="alert" className="alert alert-error alert-soft items-start text-sm">
              <WarningIcon className="flex-none" />
              <div className="flex flex-col items-start gap-1">
                <span>{dealCount > 1 ? t("shellSettings.deleteActiveDealsMany", { count: formatCount(dealCount, locale) }) : t("shellSettings.deleteActiveDeals")}</span>
                <Link href={routes.deals(locale)} className="link inline-flex min-h-11 items-center font-semibold">
                  {t("shellSettings.deleteGoToDeals")}
                </Link>
              </div>
            </div>
          ) : (
            <FormError message={remove.error ? tError(remove.error.code) : null} />
          )}
          <div className="space-y-2">
            <Label htmlFor={`${id}-email`} className="block">
              {before}
              <bdi dir="ltr" className="font-semibold">
                {email}
              </bdi>
              {after}
            </Label>
            <Input
              id={`${id}-email`}
              type="email"
              dir="ltr"
              autoComplete="off"
              value={typed}
              onChange={(event) => setTyped(event.target.value)}
            />
          </div>
          <div className="modal-action mt-0">
            <Button variant="ghost" onClick={() => dialogRef.current?.close()}>
              {t("shellCommon.cancel")}
            </Button>
            <Button type="submit" variant="danger" disabled={!matches || remove.pending || leaving}>
              {remove.pending || leaving ? t("common.loading") : t("shellSettings.deleteSubmit")}
            </Button>
          </div>
        </form>
      </div>
      <form method="dialog" className="modal-backdrop">
        <button type="submit">{t("shellCommon.close")}</button>
      </form>
    </dialog>
  );
}
