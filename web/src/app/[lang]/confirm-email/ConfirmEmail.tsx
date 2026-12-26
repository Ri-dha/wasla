"use client";

import Link from "next/link";
import { useSearchParams } from "next/navigation";
import { useEffect, useRef, useState } from "react";
import { CheckIcon, WarningIcon } from "@/components/shared/icons";
import { StateCard } from "@/components/shared/StateCard";
import { buttonVariants } from "@/components/ui/button";
import { Card } from "@/components/ui/card";
import { useI18n } from "@/i18n/I18nProvider";
import { useAuth } from "@/lib/auth/AuthProvider";
import { getDataSource, isDataError } from "@/lib/data";
import { routes } from "@/lib/routes";

type Outcome = { state: "checking" } | { state: "done"; email: string } | { state: "failed"; code: string };

/**
 * Where the link mailed to a new email address lands (THE-38). The link works once, signed in or
 * not: a good one makes the new address the account's; a used, expired or missing one says so.
 */
export function ConfirmEmail() {
  const { t, tError, locale } = useI18n();
  const { status: authStatus, reloadUser } = useAuth();
  const token = useSearchParams().get("token");
  const [outcome, setOutcome] = useState<Outcome>(token ? { state: "checking" } : { state: "failed", code: "invalid_token" });
  const started = useRef(false);

  useEffect(() => {
    // The link is single use: make sure React's dev double-effect does not spend it twice.
    if (!token || started.current) return;
    started.current = true;
    void getDataSource()
      .settings.confirmEmailChange(token)
      .then(
        (user) => setOutcome({ state: "done", email: user.email }),
        (reason) => setOutcome({ state: "failed", code: isDataError(reason) ? reason.code : "generic" }),
      );
  }, [token]);

  useEffect(() => {
    if (outcome.state === "done" && authStatus === "signedIn") void reloadUser();
    // reloadUser changes with the token; one reload after success is enough.
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [outcome.state, authStatus]);

  if (outcome.state === "checking") {
    return (
      <Card className="flex-row items-center gap-3" role="status">
        <span aria-hidden="true" className="loading loading-sm loading-spinner text-primary" />
        <p className="text-base-content/70">{t("confirmEmail.verifying")}</p>
      </Card>
    );
  }

  const signedIn = authStatus === "signedIn";
  const next = (
    <Link href={signedIn ? routes.settings(locale) : routes.login(locale)} className={buttonVariants({ variant: outcome.state === "done" ? "default" : "outline" })}>
      {signedIn ? t("confirmEmail.toSettings") : t("common.signIn")}
    </Link>
  );

  if (outcome.state === "done") {
    const [before, after] = t("confirmEmail.doneBody").split("{email}");
    return (
      <StateCard tone="success" icon={<CheckIcon />} title={t("confirmEmail.doneTitle")} action={next}>
        <p className="text-base-content/70">
          {before}
          <bdi dir="ltr" className="font-medium text-base-content">
            {outcome.email}
          </bdi>
          {after}
        </p>
      </StateCard>
    );
  }

  const expired = outcome.code === "invalid_token";
  const taken = outcome.code === "email_taken";
  return (
    <StateCard
      tone="error"
      icon={<WarningIcon />}
      title={expired ? t("confirmEmail.expiredTitle") : taken ? t("confirmEmail.takenTitle") : t("confirmEmail.failedTitle")}
      action={next}
    >
      <p className="text-base-content/70">{expired ? t("confirmEmail.expiredBody") : taken ? t("confirmEmail.takenBody") : tError(outcome.code)}</p>
    </StateCard>
  );
}
