"use client";

import Link from "next/link";
import { useState, type FormEvent } from "react";
import { Field, FormError } from "@/components/FormBits";
import { ClockIcon } from "@/components/shared/icons";
import { StateCard } from "@/components/shared/StateCard";
import { Button, buttonVariants } from "@/components/ui/button";
import { Card } from "@/components/ui/card";
import { useI18n } from "@/i18n/I18nProvider";
import { api, asProblem, type ApiProblem } from "@/lib/api/client";
import { routes } from "@/lib/routes";

/** Step 1 of a password reset: ask for the email, then always show the same confirmation. */
export function ForgotPasswordForm() {
  const { t, tError, locale } = useI18n();
  const [sent, setSent] = useState(false);
  const [problem, setProblem] = useState<ApiProblem | null>(null);
  const [pending, setPending] = useState(false);

  async function onSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const email = String(new FormData(event.currentTarget).get("email") ?? "");
    setPending(true);
    setProblem(null);
    try {
      // 202 whether or not the email has an account, so the answer never reveals who is registered.
      const { error, response } = await api.POST("/api/v1/auth/forgot-password", { body: { email } });
      if (response.ok) setSent(true);
      else setProblem(asProblem(error));
    } catch {
      setProblem({});
    }
    setPending(false);
  }

  if (sent) {
    return (
      <StateCard
        icon={<ClockIcon />}
        title={t("reset.sentTitle")}
        action={
          <Link href={routes.login(locale)} className={buttonVariants({ variant: "outline" })}>
            {t("reset.backToLogin")}
          </Link>
        }
      >
        <p role="status" className="text-base-content/70">
          {t("reset.sentBody")}
        </p>
      </StateCard>
    );
  }

  return (
    <Card>
      <form onSubmit={onSubmit} className="flex flex-col items-start gap-4.5" noValidate>
        <h2 className="text-xl leading-snug font-semibold">{t("reset.forgotTitle")}</h2>
        <p className="text-base-content/70">{t("reset.forgotBody")}</p>
        <FormError message={problem ? tError(problem.code) : null} />
        <div className="w-full">
          <Field
            name="email"
            type="email"
            label={t("auth.email")}
            placeholder="you@example.com"
            autoComplete="email"
            dir="ltr"
            problem={problem}
            required
          />
        </div>
        <Button type="submit" disabled={pending}>
          {pending ? t("common.loading") : t("reset.send")}
        </Button>
        <Link href={routes.login(locale)} className="link inline-flex min-h-11 items-center text-sm link-primary">
          {t("reset.backToLogin")}
        </Link>
      </form>
    </Card>
  );
}
