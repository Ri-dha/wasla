"use client";

import Link from "next/link";
import { useSearchParams } from "next/navigation";
import { useId, useState, type FormEvent } from "react";
import { Field, FormError } from "@/components/FormBits";
import { CheckIcon, WarningIcon } from "@/components/shared/icons";
import { StateCard } from "@/components/shared/StateCard";
import { Button, buttonVariants } from "@/components/ui/button";
import { Card } from "@/components/ui/card";
import { useI18n } from "@/i18n/I18nProvider";
import { api, asProblem, type ApiProblem } from "@/lib/api/client";
import { routes } from "@/lib/routes";

const MIN_PASSWORD = 8;

/** Step 2 of a password reset, opened from the emailed link: choose the new password. */
export function ResetPasswordForm() {
  const { t, tError, locale } = useI18n();
  const token = useSearchParams().get("token");
  const [state, setState] = useState<"form" | "done" | "invalid">(token ? "form" : "invalid");
  const [localError, setLocalError] = useState<"short" | "mismatch" | null>(null);
  const [problem, setProblem] = useState<ApiProblem | null>(null);
  const [pending, setPending] = useState(false);
  const errorId = useId();

  async function onSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (!token) return;
    const form = new FormData(event.currentTarget);
    const password = String(form.get("password") ?? "");
    const repeat = String(form.get("repeat") ?? "");
    setProblem(null);
    const invalid = password.length < MIN_PASSWORD ? "short" : password !== repeat ? "mismatch" : null;
    setLocalError(invalid);
    if (invalid) return;

    setPending(true);
    try {
      const { error, response } = await api.POST("/api/v1/auth/reset-password", { body: { token, password } });
      if (response.ok) {
        setState("done");
      } else {
        const failure = asProblem(error);
        // A used or expired link cannot be retried: send the user back to ask for a new one.
        if (failure.code === "invalid_token") setState("invalid");
        else setProblem(failure);
      }
    } catch {
      setProblem({});
    }
    setPending(false);
  }

  if (state === "done") {
    return (
      <StateCard
        tone="success"
        icon={<CheckIcon />}
        title={t("reset.doneTitle")}
        action={
          // A full page load, not a client-side link: the reset ended every session, so any
          // signed-in state still held in this tab's memory has to go.
          <a href={routes.login(locale)} className={buttonVariants()}>
            {t("common.signIn")}
          </a>
        }
      >
        <p role="status" className="text-base-content/70">
          {t("reset.doneBody")}
        </p>
      </StateCard>
    );
  }

  if (state === "invalid") {
    return (
      <StateCard
        tone="error"
        icon={<WarningIcon />}
        title={t("reset.invalidTitle")}
        action={
          <Link href={routes.forgotPassword(locale)} className={buttonVariants({ variant: "outline" })}>
            {t("reset.requestNew")}
          </Link>
        }
      >
        <p className="text-base-content/70">{t("reset.invalidBody")}</p>
      </StateCard>
    );
  }

  return (
    <Card>
      <form onSubmit={onSubmit} className="flex flex-col items-start gap-4.5" noValidate>
        <h2 className="text-xl leading-snug font-semibold">{t("reset.chooseTitle")}</h2>
        <p className="text-base-content/70">{t("reset.chooseBody")}</p>
        <FormError message={problem ? tError(problem.code) : null} />
        <div className="w-full">
          <Field
            name="password"
            type="password"
            label={t("reset.newPassword")}
            hint={t("auth.passwordHint")}
            autoComplete="new-password"
            minLength={MIN_PASSWORD}
            dir="ltr"
            problem={problem}
            invalid={localError === "short"}
            required
          />
        </div>
        <div className="w-full space-y-2">
          <Field
            name="repeat"
            type="password"
            label={t("reset.repeatPassword")}
            autoComplete="new-password"
            dir="ltr"
            problem={problem}
            invalid={localError === "mismatch"}
            aria-describedby={localError ? errorId : undefined}
            required
          />
          {localError && (
            <p id={errorId} role="alert" className="text-sm text-error">
              {localError === "short" ? t("reset.tooShort") : t("reset.mismatch")}
            </p>
          )}
        </div>
        <Button type="submit" disabled={pending}>
          {pending ? t("common.loading") : t("reset.save")}
        </Button>
      </form>
    </Card>
  );
}
