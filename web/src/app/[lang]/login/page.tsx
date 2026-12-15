import { notFound } from "next/navigation";
import { AuthPage } from "@/components/layout/AuthPage";
import { isLocale } from "@/i18n/config";
import { getDictionary } from "@/i18n/dictionaries";
import { LoginForm } from "./LoginForm";

export default async function LoginPage({ params }: PageProps<"/[lang]/login">) {
  const { lang } = await params;
  if (!isLocale(lang)) notFound();
  const { auth } = await getDictionary(lang);

  return (
    <AuthPage title={auth.loginTitle} description={auth.loginSubtitle}>
      <LoginForm />
    </AuthPage>
  );
}
