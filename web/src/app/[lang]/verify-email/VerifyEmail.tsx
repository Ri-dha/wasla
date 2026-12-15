"use client";

import Link from "next/link";
import { useSearchParams } from "next/navigation";
import { useEffect, useRef, useState } from "react";
import { FormError } from "@/components/FormBits";
import { CheckIcon, ClockIcon, WarningIcon } from "@/components/shared/icons";
import { DemoVerifyEmail } from "@/components/shell/DemoVerifyEmail";
import { StateCard } from "@/components/shared/StateCard";
import { Button, buttonVariants } from "@/components/ui/button";
import { Card } from "@/components/ui/card";
import { useI18n } from "@/i18n/I18nProvider";
import { api, asProblem, type ApiProblem } from "@/lib/api/client";
import { useAuth } from "@/lib/auth/AuthProvider";
import { isDemoMode } from "@/lib/data";
import { dashboardFor, routes } from "@/lib/routes";

type Resend = { state: "idle" | "sending" | "sent" } | { state: "failed"; problem: ApiProblem };

/**
 * One page, three outcomes:
 * - opened without a token by a signed-in user who has not verified yet (straight after sign-up):
 *   "check your inbox", with a button to send the link again;
 * - opened from the emailed link and the token is good, or the user is already verified: "verified";
 * - the token is used, expired or missing: "this link has expired".
 */
export function VerifyEmail() {
  const { t, tError, locale } = useI18n();
  const { status: authStatus, user, reloadUser, resendVerification } = useAuth();
  const token = useSearchParams().get("token");
  const [check, setCheck] = useState<"verifying" | "done" | "failed">(token ? "verifying" : "failed");
  const [problem, setProblem] = useState<ApiProblem | null>(null);
  const [resend, setResend] = useState<Resend>({ state: "idle" });
  const started = useRef(false);

  useEffect(() => {
    // Tokens are single use: make sure React's dev double-effect does not spend it twice.
    if (!token || started.current) return;
    started.current = true;
    void api
      .POST("/api/v1/auth/verify-email", { body: { token } })
      .then(({ data, error }) => {
        if (data) {
          setCheck("done");
        } else {
          setProblem(asProblem(error));
          setCheck("failed");
        }
      })
      .catch(() => {
        setProblem({});
        setCheck("failed");
      });
  }, [token]);

  useEffect(() => {
    if (check === "done" && authStatus === "signedIn") void reloadUser();
    // reloadUser changes with the token; one reload after success is enough.
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [check, authStatus]);

  async function sendAgain() {
    setResend({ state: "sending" });
    const result = await resendVerification();
    if (result.ok) {
      setResend({ state: "sent" });
      return;
    }
    setResend({ state: "failed", problem: result.problem });
    // Verified in another tab since this page loaded: show that instead of an error.
    if (result.problem.code === "already_verified") void reloadUser();
  }

  const signedIn = authStatus === "signedIn" && !!user;
  const awaitingVerification = signedIn && !user.emailVerified;

  const resendButton = (
    <Button variant="outline" onClick={sendAgain} disabled={resend.state === "sending"}>
      {resend.state === "sending" ? t("common.loading") : t("verify.resend")}
    </Button>
  );
  const resendResult = (
    <>
      {resend.state === "sent" && (
        <div role="status" className="alert alert-success alert-soft text-sm">
          <CheckIcon className="flex-none" />
          <span>{t("verify.resent")}</span>
        </div>
      )}
      {resend.state === "failed" && <FormError message={tError(resend.problem.code)} />}
    </>
  );

  // The link is still being checked, or (without a link) we do not know yet who is looking.
  if (check === "verifying" || (!token && authStatus === "loading")) {
    return (
      <Card className="flex-row items-center gap-3" role="status">
        <span aria-hidden="true" className="loading loading-sm loading-spinner text-primary" />
        <p className="text-base-content/70">{token ? t("verify.verifying") : t("common.loading")}</p>
      </Card>
    );
  }

  // Verified just now, or already verified: reopening a used link is not an error for its owner.
  const alreadyVerified = signedIn && user.emailVerified && (!token || problem?.code === "invalid_token");
  if (check === "done" || alreadyVerified) {
    return (
      <StateCard
        tone="success"
        icon={<CheckIcon />}
        title={t("verify.verifiedTitle")}
        action={
          <Link
            href={signedIn ? dashboardFor(user.role, locale) : routes.login(locale)}
            className={buttonVariants()}
          >
            {signedIn ? t("verify.continue") : t("common.signIn")}
          </Link>
        }
      >
        <p className="text-base-content/70">{t("verify.verifiedBody")}</p>
      </StateCard>
    );
  }

  if (!token && awaitingVerification) {
    const [before, after] = t("verify.inboxBody").split("{email}");
    return (
      <StateCard
        icon={<ClockIcon />}
        title={t("verify.inboxTitle")}
        action={
          <div className="flex flex-wrap items-center gap-3">
            {resendButton}
            <Link href={dashboardFor(user.role, locale)} className={buttonVariants({ variant: "ghost" })}>
              {t("verify.toDashboard")}
            </Link>
          </div>
        }
      >
        <p className="text-base-content/70">
          {before}
          <bdi dir="ltr" className="font-medium text-base-content">
            {user.email}
          </bdi>
          {after}
        </p>
        {resendResult}
        {isDemoMode && <DemoVerifyEmail />}
      </StateCard>
    );
  }

  // The link did not work. An expired or used link (or none at all) gets the "expired" card;
  // anything else (rate limit, network) says what went wrong.
  const expired = !token || problem?.code === "invalid_token";
  return (
    <StateCard
      tone="error"
      icon={<WarningIcon />}
      title={!token ? t("verify.invalidTitle") : expired ? t("verify.expiredTitle") : t("verify.failedTitle")}
      action={
        awaitingVerification ? (
          resendButton
        ) : (
          <Link
            href={signedIn ? dashboardFor(user.role, locale) : routes.login(locale)}
            className={buttonVariants({ variant: "outline" })}
          >
            {signedIn ? t("verify.continue") : t("common.signIn")}
          </Link>
        )
      }
    >
      <p className="text-base-content/70">
        {!expired
          ? tError(problem?.code)
          : awaitingVerification
            ? t("verify.expiredBodySignedIn")
            : t("verify.expiredBody")}
      </p>
      {resendResult}
    </StateCard>
  );
}
