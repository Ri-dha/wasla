import { notFound } from "next/navigation";
import { Suspense } from "react";
import { AuthPage } from "@/components/layout/AuthPage";
import { isLocale } from "@/i18n/config";
import { getDictionary } from "@/i18n/dictionaries";
import { ConfirmEmail } from "./ConfirmEmail";

export default async function ConfirmEmailPage({ params }: PageProps<"/[lang]/confirm-email">) {
  const { lang } = await params;
  if (!isLocale(lang)) notFound();
  const { confirmEmail } = await getDictionary(lang);

  return (
    <AuthPage title={confirmEmail.title}>
      {/* The card reads ?token= from the URL, which is only known at request time. */}
      <Suspense>
        <ConfirmEmail />
      </Suspense>
    </AuthPage>
  );
}
