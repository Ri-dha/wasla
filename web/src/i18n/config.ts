export const locales = ["ar", "ckb", "en"] as const;
export type Locale = (typeof locales)[number];

/** Arabic is the default: most Iraqi users read it, and it exercises the RTL layout. */
export const defaultLocale: Locale = "ar";

export const rtlLocales: ReadonlySet<Locale> = new Set(["ar", "ckb"]);

export const localeNames: Record<Locale, string> = {
  ar: "العربية",
  ckb: "کوردی",
  en: "English",
};

export const LOCALE_COOKIE = "wasla_locale";

export function isLocale(value: string | undefined | null): value is Locale {
  return !!value && (locales as readonly string[]).includes(value);
}

export function dirOf(locale: Locale): "rtl" | "ltr" {
  return rtlLocales.has(locale) ? "rtl" : "ltr";
}
