"use client";

import Link from "next/link";
import { useState } from "react";
import { ClockIcon, WarningIcon } from "@/components/shared/icons";
import { useI18n } from "@/i18n/I18nProvider";
import { useAuth } from "@/lib/auth/AuthProvider";
import { getDataSource } from "@/lib/data";
import { useData } from "@/lib/data/hooks";
import { routes } from "@/lib/routes";

/**
 * What stops the signed-in creator from applying, above everything else on the page: an
 * unverified email (with "send again"), a document still in review, or a rejected document.
 */
export function AccountBanners() {
  const { t, tError, locale } = useI18n();
  const { user, resendVerification } = useAuth();
  const review = user?.reviewStatus ?? null;
  // Only a rejected account needs the document: it carries the reviewer's note.
  const document = useData(user && review === "rejected" ? `account-document:${user.id}` : null, () => getDataSource().profiles.myDocument(), [user?.id]);
  const [resend, setResend] = useState<{ state: "idle" | "sending" | "sent" | "failed"; code?: string }>({ state: "idle" });

  if (!user) return null;
  const note = document.data?.note ?? null;

  const send = async () => {
    setResend({ state: "sending" });
    const result = await resendVerification();
    setResend(result.ok ? { state: "sent" } : { state: "failed", code: result.problem.code });
  };

  if (user.emailVerified !== false && review !== "pending" && review !== "rejected") return null;
  return (
    <div className="flex flex-col gap-3">
      {user.emailVerified === false && (
        <div role="alert" className="alert alert-soft text-base-content alert-warning">
          <WarningIcon className="flex-none" />
          <div>
            <p>
              <strong>{t("creatorCommon.bannerEmailTitle")}</strong> {t("creatorCommon.bannerEmailBody")} <bdi dir="ltr">{user.email}</bdi>
            </p>
            {resend.state === "sent" && (
              <p role="status" className="text-sm">
                {t("verify.resent")}
              </p>
            )}
            {resend.state === "failed" && <p className="text-sm text-error">{tError(resend.code)}</p>}
          </div>
          <button type="button" className="btn btn-sm min-h-11" onClick={send} disabled={resend.state === "sending"}>
            {resend.state === "sending" && <span className="loading loading-spinner loading-xs" />}
            {t("verify.resend")}
          </button>
        </div>
      )}
      {review === "pending" && (
        <div role="status" className="alert alert-info alert-soft">
          <ClockIcon className="flex-none" />
          <p>
            <strong>{t("creatorCommon.bannerReviewTitle")}</strong> {t("creatorCommon.bannerReviewBody")}
          </p>
        </div>
      )}
      {review === "rejected" && (
        <div role="alert" className="alert alert-error alert-soft">
          <WarningIcon className="flex-none" />
          <div>
            <p>
              <strong>{t("creatorCommon.bannerRejectedTitle")}</strong> {t("creatorCommon.bannerRejectedBody")}
            </p>
            {note && <p className="text-sm">{t("creatorCommon.bannerRejectedNote", { note })}</p>}
          </div>
          <Link href={`${routes.profile(locale)}#document`} className="btn btn-sm min-h-11">
            {t("creatorCommon.bannerRejectedAction")}
          </Link>
        </div>
      )}
    </div>
  );
}
