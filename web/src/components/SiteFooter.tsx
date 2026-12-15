"use client";

import Link from "next/link";
import { localeNames, locales } from "@/i18n/config";
import { useI18n } from "@/i18n/I18nProvider";
import { routes } from "@/lib/routes";

export function SiteFooter() {
  const { t, locale } = useI18n();
  const link = "inline-flex min-h-11 items-center text-primary hover:underline";
  return (
    <footer className="flex flex-wrap items-center justify-between gap-x-4 gap-y-1 border-t border-base-300 bg-base-100 px-4 py-3 text-sm text-base-content/70 sm:px-6">
      <span>{t("footer.copyright")}</span>
      <div className="flex flex-wrap items-center gap-x-4">
        <nav aria-label={t("footer.links")} className="flex items-center gap-4">
          <Link href={routes.privacy(locale)} className={link}>
            {t("footer.privacy")}
          </Link>
          <Link href={routes.terms(locale)} className={link}>
            {t("footer.terms")}
          </Link>
        </nav>
        <span>
          {locales.map((l, i) => (
            <span key={l}>
              {i > 0 && " · "}
              <span lang={l}>{localeNames[l]}</span>
            </span>
          ))}
        </span>
      </div>
    </footer>
  );
}
