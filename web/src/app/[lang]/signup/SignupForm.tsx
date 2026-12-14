"use client";

import Link from "next/link";
import { useRouter, useSearchParams } from "next/navigation";
import { useState, type FormEvent } from "react";
import { FormError, Field } from "@/components/FormBits";
import { Button } from "@/components/ui/button";
import { Card, CardTitle } from "@/components/ui/card";
import { useI18n } from "@/i18n/I18nProvider";
import type { ApiProblem } from "@/lib/api/client";
import { useAuth } from "@/lib/auth/AuthProvider";
import { cn } from "@/lib/utils";

type Role = "BRAND" | "CREATOR";

export function SignupForm() {
  const { t, tError, locale } = useI18n();
  const { signup } = useAuth();
  const router = useRouter();
  const initialRole = useSearchParams().get("role") === "CREATOR" ? "CREATOR" : "BRAND";
  const [role, setRole] = useState<Role>(initialRole);
  const [problem, setProblem] = useState<ApiProblem | null>(null);
  const [pending, setPending] = useState(false);

  async function onSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const form = new FormData(event.currentTarget);
    setPending(true);
    setProblem(null);
    const result = await signup({
      role,
      displayName: String(form.get("displayName") ?? ""),
      email: String(form.get("email") ?? ""),
      password: String(form.get("password") ?? ""),
      locale,
    });
    setPending(false);
    if (result.ok) router.push(`/${locale}/dashboard`);
    else setProblem(result.problem);
  }

  const roles: { value: Role; label: string; hint: string }[] = [
    { value: "BRAND", label: t("auth.roleBrand"), hint: t("auth.roleBrandHint") },
    { value: "CREATOR", label: t("auth.roleCreator"), hint: t("auth.roleCreatorHint") },
  ];

  return (
    <Card className="mx-auto w-full max-w-md">
      <CardTitle>{t("auth.signupTitle")}</CardTitle>
      <form onSubmit={onSubmit} className="mt-6 space-y-5" noValidate>
        <fieldset className="space-y-2">
          <legend className="mb-2 text-sm font-medium">{t("auth.role")}</legend>
          <div className="grid grid-cols-2 gap-3">
            {roles.map((r) => (
              <label
                key={r.value}
                className={cn(
                  "cursor-pointer rounded-md border p-3 text-start has-[:focus-visible]:ring-2 has-[:focus-visible]:ring-primary",
                  role === r.value ? "border-primary bg-primary/5" : "border-base-300",
                )}
              >
                <input
                  type="radio"
                  name="role"
                  value={r.value}
                  checked={role === r.value}
                  onChange={() => setRole(r.value)}
                  className="sr-only"
                />
                <span className="block font-medium">{r.label}</span>
                <span className="block text-xs text-base-content/70">{r.hint}</span>
              </label>
            ))}
          </div>
        </fieldset>
        <Field
          name="displayName"
          label={role === "BRAND" ? t("auth.displayNameBrand") : t("auth.displayNameCreator")}
          autoComplete={role === "BRAND" ? "organization" : "name"}
          problem={problem}
          required
        />
        <Field name="email" type="email" label={t("auth.email")} autoComplete="email" dir="ltr" problem={problem} required />
        <Field
          name="password"
          type="password"
          label={t("auth.password")}
          hint={t("auth.passwordHint")}
          autoComplete="new-password"
          minLength={8}
          dir="ltr"
          problem={problem}
          required
        />
        <FormError message={problem ? tError(problem.code) : null} />
        <Button type="submit" className="w-full" disabled={pending}>
          {pending ? t("common.loading") : t("auth.submitSignup")}
        </Button>
        <p className="text-center text-sm text-base-content/70">
          {t("auth.haveAccount")}{" "}
          <Link href={`/${locale}/login`} className="font-medium text-primary hover:underline">
            {t("common.signIn")}
          </Link>
        </p>
      </form>
    </Card>
  );
}
