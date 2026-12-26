"use client";

import Link from "next/link";
import { useId, useState, type FormEvent, type RefObject } from "react";
import { FormError } from "@/components/FormBits";
import { WarningIcon } from "@/components/shared/icons";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { useI18n, type I18nKey } from "@/i18n/I18nProvider";
import { useAuth } from "@/lib/auth/AuthProvider";
import { getDataSource, type DataError, type DeletePreview } from "@/lib/data";
import { useAction } from "@/lib/data/hooks";
import { routes } from "@/lib/routes";
import { formatCount } from "../time";

const closures: { count: keyof DeletePreview; label: I18nKey }[] = [
  { count: "openCampaigns", label: "shellSettings.deleteClosesOpenCampaigns" },
  { count: "draftCampaigns", label: "shellSettings.deleteClosesDrafts" },
  { count: "applicantsToReject", label: "shellSettings.deleteClosesApplicants" },
  { count: "invitationsToWithdraw", label: "shellSettings.deleteClosesSentInvitations" },
  { count: "applicationsToWithdraw", label: "shellSettings.deleteClosesApplications" },
  { count: "invitationsToDecline", label: "shellSettings.deleteClosesInvitations" },
];

/**
 * Delete account: the dialog lists what will be closed, then the user types their email and their
 * password to confirm. Deals in progress block it.
 */
export function DeleteAccountDialog({
  dialogRef,
  email,
  preview,
  previewLoading,
  previewError,
}: {
  dialogRef: RefObject<HTMLDialogElement | null>;
  email: string;
  /** What deleting would close; null until it has loaded. The page loads it when it opens the dialog. */
  preview: DeletePreview | null;
  previewLoading: boolean;
  previewError: DataError | null;
}) {
  const { t, tError, locale } = useI18n();
  const { logout } = useAuth();
  const ds = getDataSource();
  const id = useId();
  const [typed, setTyped] = useState("");
  const [password, setPassword] = useState("");
  const [leaving, setLeaving] = useState(false);
  const remove = useAction((secret: string) => ds.settings.deleteAccount(secret).then(() => true));

  const matches = typed.trim().toLowerCase() === email.toLowerCase();
  const [before, after] = t("shellSettings.deleteConfirmLabel").split("{email}");

  async function onSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (!matches || !password) return;
    const done = await remove.run(password);
    if (!done) return;
    setLeaving(true);
    // The account is gone: end the session and load the home page fresh.
    await logout(routes.home(locale));
  }

  const dealCount = remove.error?.code === "active_deals" ? Math.max(preview?.activeDeals ?? 0, 1) : (preview?.activeDeals ?? 0);
  const blockedByDeals = dealCount > 0;
  const wrongPassword = remove.error?.code === "wrong_credentials";
  const closing = preview ? closures.filter(({ count }) => preview[count] > 0) : [];

  return (
    <dialog
      ref={dialogRef}
      className="modal"
      aria-labelledby={`${id}-title`}
      onClose={() => {
        setTyped("");
        setPassword("");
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
            <FormError
              message={wrongPassword ? t("shellSettings.passwordCurrentWrong") : remove.error ? tError(remove.error.code) : previewError ? tError(previewError.code) : null}
            />
          )}
          {previewLoading && !preview && <p className="text-sm text-base-content/70">{t("common.loading")}</p>}
          {preview && !blockedByDeals && (
            <div className="rounded-box bg-base-200 p-3 text-sm">
              {closing.length === 0 ? (
                <p>{t("shellSettings.deleteClosesNothing")}</p>
              ) : (
                <>
                  <p className="font-medium">{t("shellSettings.deleteWillClose")}</p>
                  <ul className="mt-1 list-disc ps-5">
                    {closing.map(({ count, label }) => (
                      <li key={count}>{t(label, { count: formatCount(preview[count], locale) })}</li>
                    ))}
                  </ul>
                </>
              )}
            </div>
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
          <div className="space-y-2">
            <Label htmlFor={`${id}-password`}>{t("shellSettings.deletePassword")}</Label>
            <Input
              id={`${id}-password`}
              type="password"
              dir="ltr"
              autoComplete="current-password"
              value={password}
              onChange={(event) => setPassword(event.target.value)}
              aria-invalid={wrongPassword}
            />
          </div>
          <div className="modal-action mt-0">
            <Button variant="ghost" onClick={() => dialogRef.current?.close()}>
              {t("shellCommon.cancel")}
            </Button>
            <Button type="submit" variant="danger" disabled={!matches || !password || blockedByDeals || remove.pending || leaving}>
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
