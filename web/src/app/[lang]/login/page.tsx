"use client";

import Link from "next/link";
import { useRouter } from "next/navigation";
import { useState, type FormEvent } from "react";
import { PageContainer } from "@/components/layout/PageContainer";
import { Field, FormError } from "@/components/FormBits";
import { Button } from "@/components/ui/button";
import { Card, CardTitle } from "@/components/ui/card";
import { useI18n } from "@/i18n/I18nProvider";
import type { ApiProblem } from "@/lib/api/client";
import { useAuth } from "@/lib/auth/AuthProvider";

export default function LoginPage() {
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
    if (result.ok) router.push(`/${locale}/dashboard`);
    else setProblem(result.problem);
  }

  return (
    <PageContainer narrow>
      <Card className="mx-auto w-full max-w-md">
        <CardTitle>{t("auth.loginTitle")}</CardTitle>
        <form onSubmit={onSubmit} className="mt-6 space-y-5" noValidate>
          <Field
            name="email"
            type="email"
            label={t("auth.email")}
            autoComplete="email"
            dir="ltr"
            problem={problem}
            required
          />
          <Field
            name="password"
            type="password"
            label={t("auth.password")}
            autoComplete="current-password"
            dir="ltr"
            problem={problem}
            required
          />
          <FormError message={problem ? tError(problem.code) : null} />
          <Button type="submit" className="w-full" disabled={pending}>
            {pending ? t("common.loading") : t("auth.submitLogin")}
          </Button>
          <p className="text-center text-sm text-base-content/70">
            {t("auth.noAccount")}{" "}
            <Link href={`/${locale}/signup`} className="font-medium text-primary hover:underline">
              {t("common.signUp")}
            </Link>
          </p>
        </form>
      </Card>
    </PageContainer>
  );
}
