"use client";

import Link from "next/link";
import { LanguageSwitcher } from "@/components/LanguageSwitcher";
import { Button, buttonVariants } from "@/components/ui/button";
import { useI18n } from "@/i18n/I18nProvider";
import { useAuth } from "@/lib/auth/AuthProvider";

export function SiteHeader() {
  const { t, locale } = useI18n();
  const { status, logout } = useAuth();

  return (
    <header className="border-b border-base-300">
      <div className="mx-auto flex max-w-5xl items-center justify-between gap-4 px-4 py-3">
        <Link href={`/${locale}`} className="text-xl font-bold text-primary">
          {t("common.appName")}
        </Link>
        <nav className="flex items-center gap-2">
          <LanguageSwitcher />
          {status === "signedIn" ? (
            <>
              <Link href={`/${locale}/dashboard`} className={buttonVariants({ variant: "ghost", size: "sm" })}>
                {t("dashboard.title")}
              </Link>
              <Button
                variant="outline"
                size="sm"
                onClick={() => void logout(`/${locale}`)}
              >
                {t("common.signOut")}
              </Button>
            </>
          ) : status === "signedOut" ? (
            <>
              <Link href={`/${locale}/login`} className={buttonVariants({ variant: "ghost", size: "sm" })}>
                {t("common.signIn")}
              </Link>
              <Link href={`/${locale}/signup`} className={buttonVariants({ size: "sm" })}>
                {t("common.signUp")}
              </Link>
            </>
          ) : null}
        </nav>
      </div>
    </header>
  );
}
