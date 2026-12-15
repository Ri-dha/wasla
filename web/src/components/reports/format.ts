"use client";

import { useMemo } from "react";
import type { Locale } from "@/i18n/config";
import { useI18n } from "@/i18n/I18nProvider";
import { DEMO_TODAY, isDemoMode } from "@/lib/data";

const TIME_ZONE = "Asia/Baghdad";
const DAY_MS = 86_400_000;

const tagOf = (locale: Locale) => (locale === "ckb" ? "ckb-IQ" : `${locale}-IQ`);

/** A timestamp, a calendar day (`YYYY-MM-DD`) or a month (`YYYY-MM`) as a Date inside that day in Baghdad. */
function toDate(iso: string): Date {
  if (/^\d{4}-\d{2}$/.test(iso)) return new Date(`${iso}-15T12:00:00+03:00`);
  if (/^\d{4}-\d{2}-\d{2}$/.test(iso)) return new Date(`${iso}T12:00:00+03:00`);
  return new Date(iso);
}

/** Today's calendar day: the fixed demo day in demo mode, the real one otherwise. */
export function todayIso(): string {
  return isDemoMode ? DEMO_TODAY : new Date().toISOString().slice(0, 10);
}

function dayNumber(iso: string): number {
  const [y, m, d] = iso.slice(0, 10).split("-").map(Number);
  return Math.floor(Date.UTC(y, m - 1, d) / DAY_MS);
}

/** Whole days from the day of `iso` until today; 0 for today. */
export function daysSince(iso: string): number {
  return dayNumber(todayIso()) - dayNumber(iso);
}

/** Dates and numbers in the page's language. */
export function useFormat() {
  const { locale } = useI18n();
  return useMemo(() => {
    const tag = tagOf(locale);
    const date = (options: Intl.DateTimeFormatOptions) => {
      const format = new Intl.DateTimeFormat(tag, { timeZone: TIME_ZONE, ...options });
      return (iso: string) => format.format(toDate(iso));
    };
    const number = new Intl.NumberFormat(tag);
    const compact = new Intl.NumberFormat(tag, { notation: "compact", maximumFractionDigits: 1 });
    const percent = new Intl.NumberFormat(tag, { style: "percent", minimumFractionDigits: 1, maximumFractionDigits: 1 });
    const signed = new Intl.NumberFormat(tag, { signDisplay: "always" });
    const list = new Intl.ListFormat(tag, { type: "conjunction" });
    return {
      /** 12 Mar */
      day: date({ day: "numeric", month: "short" }),
      /** 12 Mar 2027 */
      dayYear: date({ day: "numeric", month: "short", year: "numeric" }),
      /** 12 Mar, 06:00 */
      dayTime: date({ day: "numeric", month: "short", hour: "2-digit", minute: "2-digit" }),
      /** Mar */
      monthShort: date({ month: "short" }),
      /** March */
      monthLong: date({ month: "long" }),
      /** Mar 2027 */
      monthYear: date({ month: "short", year: "numeric" }),
      number: (value: number) => number.format(value),
      /** 1.6M, 41K */
      compact: (value: number) => compact.format(value),
      /** `6.1` -> 6.1% */
      percent: (value: number) => percent.format(value / 100),
      /** +5,100, kept left to right so the sign stays in front of the digits inside Arabic text. */
      signed: (value: number) => `\u2066${signed.format(value)}\u2069`,
      list: (items: string[]) => list.format(items),
    };
  }, [locale]);
}

export type Format = ReturnType<typeof useFormat>;
