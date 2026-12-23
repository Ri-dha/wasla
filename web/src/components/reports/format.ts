"use client";

import { useMemo } from "react";
import { useI18n } from "@/i18n/I18nProvider";
import { DEMO_TODAY, isDemoMode } from "@/lib/data";
import { baghdadToday, formatDate, formatList, formatNumber, formatPercent, type DateStyle } from "@/lib/format";

const DAY_MS = 86_400_000;

/** Today's calendar day in Baghdad: the fixed demo day in demo mode, the real one otherwise. */
export function todayIso(): string {
  return isDemoMode ? DEMO_TODAY : baghdadToday();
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
    const date = (style: DateStyle) => (iso: string) => formatDate(iso, locale, style);
    return {
      /** 12 Mar */
      day: date("day"),
      /** 12 Mar 2027 */
      dayYear: date("dayYear"),
      /** 12 Mar, 06:00 */
      dayTime: date("dayTime"),
      /** Mar */
      monthShort: date("monthShort"),
      /** March */
      monthLong: date("month"),
      /** Mar 2027 */
      monthYear: date("monthYear"),
      number: (value: number) => formatNumber(value, locale),
      /** 1.6M, 41K */
      compact: (value: number) => formatNumber(value, locale, { compact: true }),
      /** `6.1` -> 6.1% */
      percent: (value: number) => formatPercent(value, locale, 1),
      /** +5,100, kept left to right so the sign stays in front of the digits inside Arabic text. */
      signed: (value: number) => `\u2066${formatNumber(value, locale, { signed: true })}\u2069`,
      list: (items: string[]) => formatList(items, locale, "and"),
    };
  }, [locale]);
}

export type Format = ReturnType<typeof useFormat>;
