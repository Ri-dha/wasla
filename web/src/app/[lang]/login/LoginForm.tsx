"use client";

import Link from "next/link";
import { useRouter } from "next/navigation";
import { useState, type FormEvent } from "react";
import { Field, FormError } from "@/components/FormBits";
import { GoogleSignIn } from "@/components/GoogleSignIn";
import { DemoPersonaPicker } from "@/components/shell/DemoPersonaPicker";
import { Button } from "@/components/ui/button";
import { Card } from "@/components/ui/card";
import { useI18n } from "@/i18n/I18nProvider";
import type { ApiProblem } from "@/lib/api/client";
import { useAuth } from "@/lib/auth/AuthProvider";
import { isDemoMode } from "@/lib/data";
import { routes } from "@/lib/routes";

export function LoginForm() {
  const { t, tError, locale } = useI18n();
  const { login } = useAuth();
  const router = useRouter();
  const [problem, setProblem] = useState<ApiProblem | null>(null);
  const [pending, setPending] = useState(false);

  async function onSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const form = new FormData(event.currentTarget);
    setPending(true);
    setProblem(null);
    const result = await login({
      email: String(form.get("email") ?? ""),
      password: String(form.get("password") ?? ""),
    });
    setPending(false);
    if (result.ok) router.push(routes.dashboard(locale));
    else setProblem(result.problem);
  }

  return (
    <>
      <Card>
        <form onSubmit={onSubmit} className="flex flex-col gap-5" noValidate>
          {/* Covers a wrong password and, after too many attempts, the rate limit (429). */}
          <FormError message={problem ? tError(problem.code) : null} />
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
          <Field
            name="password"
            type="password"
            label={t("auth.password")}
            labelAction={
              <Link href={routes.forgotPassword(locale)} className="link inline-flex min-h-11 items-center text-sm link-primary">
                {t("auth.forgotLink")}
              </Link>
            }
            autoComplete="current-password"
            dir="ltr"
            problem={problem}
            invalid={problem?.code === "invalid_credentials"}
            required
          />
          <Button type="submit" block disabled={pending}>
            {pending ? t("common.loading") : t("auth.submitLogin")}
          </Button>
          <GoogleSignIn />
        </form>
      </Card>
      {isDemoMode && <DemoPersonaPicker />}
      <p className="text-center">
        {t("auth.noAccount")}{" "}
        <Link href={routes.signup(locale)} className="link inline-flex min-h-11 items-center font-semibold link-primary">
          {t("auth.createAccount")}
        </Link>
      </p>
    </>
  );
}
