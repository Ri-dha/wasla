"use client";

import Link from "next/link";
import { useState } from "react";
import { ClockIcon, WarningIcon } from "@/components/shared/icons";
import { Button } from "@/components/ui/button";
import { useI18n } from "@/i18n/I18nProvider";
import { useAuth } from "@/lib/auth/AuthProvider";
import { getDataSource } from "@/lib/data";
import { useData } from "@/lib/data/hooks";
import { routes } from "@/lib/routes";

/**
 * What stands between the signed-in account and publishing: an unverified email, a document still
 * in review, or a rejected document. Shows nothing when the account is clear.
 */
export function AccountBanners() {
  const { t, tError, locale } = useI18n();
  const { user, resendVerification } = useAuth();
  const account = useData(user ? `brand:account:${user.id}` : null, async () => {
    const ds = getDataSource();
    const [current, document] = await Promise.all([ds.session.currentUser(), ds.profiles.myDocument()]);
    return { reviewStatus: current?.reviewStatus ?? "approved", document };
  });
  const [resend, setResend] = useState<{ state: "idle" | "sending" | "sent" } | { state: "failed"; code?: string }>({ state: "idle" });

  if (!user) return null;
  const review = account.data?.reviewStatus;
  const note = account.data?.document?.note;

  const sendAgain = async () => {
    setResend({ state: "sending" });
    const result = await resendVerification();
    setResend(result.ok ? { state: "sent" } : { state: "failed", code: result.problem.code });
  };

  const unverified = user.emailVerified === false;
  if (!unverified && review !== "pending" && review !== "rejected") return null;

  return (
    <div className="flex flex-col gap-3">
      {unverified && (
        <div role="status" className="alert alert-warning alert-soft text-base-content">
          <WarningIcon className="flex-none" />
          <div className="min-w-0">
            <p>{t("brandDashboard.verifyBanner")}</p>
            <p className="text-sm">
              <bdi dir="ltr">{user.email}</bdi>
            </p>
            {resend.state === "sent" && <p className="text-sm font-medium">{t("brandDashboard.resent")}</p>}
            {resend.state === "failed" && <p className="text-sm font-medium text-error">{tError(resend.code)}</p>}
          </div>
          <Button variant="outline" size="sm" onClick={sendAgain} disabled={resend.state === "sending"}>
            {resend.state === "sending" && <span className="loading loading-spinner loading-xs" aria-hidden="true" />}
            {t("brandDashboard.resend")}
          </Button>
        </div>
      )}
      {review === "pending" && (
        <div role="status" className="alert alert-info alert-soft">
          <ClockIcon className="flex-none" />
          <div className="min-w-0">
            <p className="font-medium">{t("brandDashboard.reviewPendingTitle")}</p>
            <p className="text-sm">{t("brandDashboard.reviewPendingBody")}</p>
          </div>
          <Link href={routes.profile(locale)} className="btn btn-outline btn-sm min-h-9">
            {t("brandDashboard.completeProfile")}
          </Link>
        </div>
      )}
      {review === "rejected" && (
        <div role="alert" className="alert alert-error alert-soft">
          <WarningIcon className="flex-none" />
          <div className="min-w-0">
            <p className="font-medium">{t("brandDashboard.reviewRejectedTitle")}</p>
            <p className="text-sm">{note ? t("brandDashboard.reviewRejectedNote", { note }) : t("brandDashboard.reviewRejectedBody")}</p>
          </div>
          <Link href={routes.profile(locale)} className="btn btn-outline btn-sm min-h-9">
            {t("brandDashboard.uploadNewDocument")}
          </Link>
        </div>
      )}
    </div>
  );
}
