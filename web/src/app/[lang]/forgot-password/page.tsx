import { notFound } from "next/navigation";
import { AuthPage } from "@/components/layout/AuthPage";
import { isLocale } from "@/i18n/config";
import { getDictionary } from "@/i18n/dictionaries";
import { ForgotPasswordForm } from "./ForgotPasswordForm";

export default async function ForgotPasswordPage({ params }: PageProps<"/[lang]/forgot-password">) {
  const { lang } = await params;
  if (!isLocale(lang)) notFound();
  const { reset } = await getDictionary(lang);

  return (
    <AuthPage title={reset.title}>
      <ForgotPasswordForm />
    </AuthPage>
  );
}
