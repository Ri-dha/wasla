import { notFound } from "next/navigation";
import { Suspense } from "react";
import { AuthPage } from "@/components/layout/AuthPage";
import { isLocale } from "@/i18n/config";
import { getDictionary } from "@/i18n/dictionaries";
import { SignupForm } from "./SignupForm";

export default async function SignupPage({ params }: PageProps<"/[lang]/signup">) {
  const { lang } = await params;
  if (!isLocale(lang)) notFound();
  const { auth } = await getDictionary(lang);

  return (
    <AuthPage title={auth.signupTitle} description={auth.signupSubtitle} width="md">
      {/* The form reads ?role= from the URL, which is only known at request time. */}
      <Suspense>
        <SignupForm />
      </Suspense>
    </AuthPage>
  );
}
