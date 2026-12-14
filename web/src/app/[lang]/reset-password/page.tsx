import { notFound } from "next/navigation";
import { Suspense } from "react";
import { AuthPage } from "@/components/layout/AuthPage";
import { isLocale } from "@/i18n/config";
import { getDictionary } from "@/i18n/dictionaries";
import { ResetPasswordForm } from "./ResetPasswordForm";

export default async function ResetPasswordPage({ params }: PageProps<"/[lang]/reset-password">) {
  const { lang } = await params;
  if (!isLocale(lang)) notFound();
  const { reset } = await getDictionary(lang);

  return (
    <AuthPage title={reset.title}>
      {/* The form reads ?token= from the URL, which is only known at request time. */}
      <Suspense>
        <ResetPasswordForm />
      </Suspense>
    </AuthPage>
  );
}
