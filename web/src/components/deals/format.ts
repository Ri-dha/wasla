"use client";

import { useMemo } from "react";
import { useI18n } from "@/i18n/I18nProvider";
import { baghdadToday, formatDate, formatNumber } from "@/lib/format";
import { DEMO_TODAY, isDemoMode, textOf, type DealSummary, type Locale } from "@/lib/data";

const DAY_MS = 86_400_000;
export const MAX_FILE_BYTES = 10 * 1024 * 1024;
/** The fragment that opens the Work tab at the creator's submit form. */
export const SUBMIT_ANCHOR = "submit";
/** The fragment that opens the Work tab at the payment the viewer has to act on. */
export const PAYMENT_ANCHOR = "payment";

/** Today's calendar day in Baghdad: the fixed demo day in demo mode, the real one otherwise. */
export function todayIso(): string {
  return isDemoMode ? DEMO_TODAY : baghdadToday();
}

function dayNumber(day: string): number {
  const [y, m, d] = day.slice(0, 10).split("-").map(Number);
  return Math.floor(Date.UTC(y, m - 1, d) / DAY_MS);
}

/** Whole days from `from` to `to`; negative when `to` is earlier. */
export function daysBetween(from: string, to: string): number {
  return dayNumber(to) - dayNumber(from);
}

/** Keeps only digits (Arabic-Indic and Persian ones become Latin) with no leading zeros. */
export function digitsOnly(value: string): string {
  return value
    .replace(/[٠-٩]/g, (d) => String(d.charCodeAt(0) - 0x660))
    .replace(/[۰-۹]/g, (d) => String(d.charCodeAt(0) - 0x6f0))
    .replace(/\D/g, "")
    .replace(/^0+(?=\d)/, "");
}

/** "1500000" -> "1,500,000", for amount inputs (always left-to-right Latin digits). */
export function groupDigits(digits: string): string {
  return digits.replace(/\B(?=(\d{3})+(?!\d))/g, ",");
}

/** Dates, relative days and file sizes in the page's language, on the Baghdad clock. */
export function useDealFormat() {
  const { locale, t } = useI18n();
  return useMemo(() => {
    const today = todayIso();
    const number = (n: number) => formatNumber(n, locale, { maximumFractionDigits: 1 });
    const sameYear = (iso: string) => iso.slice(0, 4) === today.slice(0, 4);

    /** "6 Mar" (with the year when it is not this year). */
    const day = (iso: string) => formatDate(iso, locale, sameYear(iso) ? "day" : "dayYear");
    /** "6 March". */
    const dayLong = (iso: string) => formatDate(iso, locale, sameYear(iso) ? "dayLong" : "dayLongYear");
    const time = (iso: string) => formatDate(iso, locale, "time");
    /** "6 Mar at 14:20". */
    const dayTime = (iso: string) => t("dealsCommon.dateAtTime", { date: day(iso), time: time(iso) });
    /** "in 2 days", "today", "3 days late", against today. */
    const relative = (dueDate: string) => {
      const days = daysBetween(today, dueDate);
      if (days === 0) return t("dealsCommon.dueToday");
      if (days === 1) return t("dealsCommon.dueTomorrow");
      if (days > 1) return t("dealsCommon.dueInDays", { days: number(days) });
      return late(-days);
    };
    /** "1 day late", "3 days late". */
    const late = (days: number) => (days === 1 ? t("dealsCommon.lateOneDay") : t("dealsCommon.lateDays", { days: number(days) }));
    const isLate = (dueDate: string) => daysBetween(today, dueDate) < 0;
    const fileSize = (bytes: number) =>
      bytes >= 1024 * 1024
        ? t("dealsCommon.sizeMb", { size: number(bytes / (1024 * 1024)) })
        : t("dealsCommon.sizeKb", { size: number(Math.max(1, Math.round(bytes / 1024))) });
    const count = (n: number) => number(n);
    return { today, day, dayLong, time, dayTime, relative, late, isLate, fileSize, count };
  }, [locale, t]);
}

/** Both sides' names in the reader's language. */
export function partyNames(deal: Pick<DealSummary, "brand" | "creator">, locale: Locale) {
  return {
    brand: textOf(deal.brand, "name", locale),
    creator: textOf(deal.creator, "displayName", locale),
  };
}
