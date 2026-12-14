"use client";

import { createContext, useContext, useMemo, type ReactNode } from "react";
import { dirOf, type Locale } from "./config";
import type { Dictionary } from "./dictionaries";

type Section = keyof Dictionary;
export type I18nKey = { [S in Section]: `${S}.${Extract<keyof Dictionary[S], string>}` }[Section];

interface I18n {
  locale: Locale;
  dir: "rtl" | "ltr";
  /** Looks up "section.key" and fills {placeholders}. */
  t: (key: I18nKey, values?: Record<string, string | number>) => string;
  /** Translates an API error code, falling back to the generic message. */
  tError: (code: string | undefined) => string;
}

const I18nContext = createContext<I18n | null>(null);

export function I18nProvider({
  locale,
  dictionary,
  children,
}: {
  locale: Locale;
  dictionary: Dictionary;
  children: ReactNode;
}) {
  const value = useMemo<I18n>(() => {
    const lookup = (section: string, name: string): string | undefined =>
      (dictionary as unknown as Record<string, Record<string, string>>)[section]?.[name];
    const t: I18n["t"] = (key, values) => {
      const [section, name] = key.split(".");
      let text = lookup(section, name) ?? key;
      for (const [k, v] of Object.entries(values ?? {})) {
        text = text.replaceAll(`{${k}}`, String(v));
      }
      return text;
    };
    const tError: I18n["tError"] = (code) => lookup("errors", code ?? "") ?? dictionary.errors.generic;
    return { locale, dir: dirOf(locale), t, tError };
  }, [locale, dictionary]);

  return <I18nContext.Provider value={value}>{children}</I18nContext.Provider>;
}

export function useI18n(): I18n {
  const ctx = useContext(I18nContext);
  if (!ctx) throw new Error("useI18n must be used inside I18nProvider");
  return ctx;
}
