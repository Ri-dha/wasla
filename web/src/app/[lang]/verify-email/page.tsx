import { notFound } from "next/navigation";
import { Suspense } from "react";
import { AuthPage } from "@/components/layout/AuthPage";
import { isLocale } from "@/i18n/config";
import { getDictionary } from "@/i18n/dictionaries";
import { VerifyEmail } from "./VerifyEmail";

export default async function VerifyEmailPage({ params }: PageProps<"/[lang]/verify-email">) {
  const { lang } = await params;
  if (!isLocale(lang)) notFound();
  const { verify } = await getDictionary(lang);

  return (
    <AuthPage title={verify.title}>
      {/* The card reads ?token= from the URL, which is only known at request time. */}
      <Suspense>
        <VerifyEmail />
      </Suspense>
    </AuthPage>
  );
}
