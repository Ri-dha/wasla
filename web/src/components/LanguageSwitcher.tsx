"use client";

import { usePathname, useRouter } from "next/navigation";
import { useId } from "react";
import { GlobeIcon } from "@/components/shared/icons";
import { LOCALE_COOKIE, isLocale, localeNames, locales } from "@/i18n/config";
import { useI18n } from "@/i18n/I18nProvider";

export function LanguageSwitcher() {
  const { locale, t } = useI18n();
  const pathname = usePathname();
  const router = useRouter();
  const id = useId();

  return (
    <div className="flex items-center gap-1 text-base-content/70">
      <label htmlFor={id}>
        <GlobeIcon />
        <span className="sr-only">{t("common.language")}</span>
      </label>
      <select
        id={id}
        value={locale}
        onChange={(event) => {
          const next = event.target.value;
          if (!isLocale(next)) return;
          document.cookie = `${LOCALE_COOKIE}=${next}; path=/; max-age=31536000; samesite=lax`;
          const rest = pathname.split("/").slice(2).join("/");
          router.push(`/${next}${rest ? `/${rest}` : ""}${window.location.search}`);
        }}
        className="select h-11 w-auto select-ghost font-medium"
      >
        {locales.map((l) => (
          <option key={l} value={l} lang={l}>
            {localeNames[l]}
          </option>
        ))}
      </select>
    </div>
  );
}
