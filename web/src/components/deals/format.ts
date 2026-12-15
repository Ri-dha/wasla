"use client";

import { useMemo } from "react";
import { useI18n } from "@/i18n/I18nProvider";
import { DEMO_TODAY, isDemoMode, textOf, type DealSummary, type Locale } from "@/lib/data";

const DAY_MS = 86_400_000;
export const MAX_FILE_BYTES = 10 * 1024 * 1024;

/** Today's calendar day: the fixed demo day in demo mode, the real one otherwise. */
export function todayIso(): string {
  if (isDemoMode) return DEMO_TODAY;
  const now = new Date();
  const pad = (n: number) => String(n).padStart(2, "0");
  return `${now.getFullYear()}-${pad(now.getMonth() + 1)}-${pad(now.getDate())}`;
}

function dayNumber(day: string): number {
  const [y, m, d] = day.slice(0, 10).split("-").map(Number);
  return Math.floor(Date.UTC(y, m - 1, d) / DAY_MS);
}

/** Whole days from `from` to `to`; negative when `to` is earlier. */
export function daysBetween(from: string, to: string): number {
  return dayNumber(to) - dayNumber(from);
}

/** A calendar day (`YYYY-MM-DD`) is read as noon in Baghdad so it never slips to the day before. */
function toDate(iso: string): Date {
  return new Date(iso.length === 10 ? `${iso}T12:00:00+03:00` : iso);
}

function localeTag(locale: Locale): string {
  return locale === "ckb" ? "ckb-IQ" : `${locale}-IQ`;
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
    const tag = localeTag(locale);
    const today = todayIso();
    const zone = "Asia/Baghdad";
    const short = new Intl.DateTimeFormat(tag, { day: "numeric", month: "short", timeZone: zone });
    const shortYear = new Intl.DateTimeFormat(tag, { day: "numeric", month: "short", year: "numeric", timeZone: zone });
    const long = new Intl.DateTimeFormat(tag, { day: "numeric", month: "long", timeZone: zone });
    const longYear = new Intl.DateTimeFormat(tag, { day: "numeric", month: "long", year: "numeric", timeZone: zone });
    const clock = new Intl.DateTimeFormat(tag, { hour: "2-digit", minute: "2-digit", hourCycle: "h23", timeZone: zone });
    const number = new Intl.NumberFormat(tag, { maximumFractionDigits: 1 });
    const sameYear = (iso: string) => iso.slice(0, 4) === today.slice(0, 4);

    /** "6 Mar" (with the year when it is not this year). */
    const day = (iso: string) => (sameYear(iso) ? short : shortYear).format(toDate(iso));
    /** "6 March". */
    const dayLong = (iso: string) => (sameYear(iso) ? long : longYear).format(toDate(iso));
    const time = (iso: string) => clock.format(toDate(iso));
    /** "6 Mar at 14:20". */
    const dayTime = (iso: string) => t("dealsCommon.dateAtTime", { date: day(iso), time: time(iso) });
    /** "in 2 days", "today", "3 days late", against today. */
    const relative = (dueDate: string) => {
      const days = daysBetween(today, dueDate);
      if (days === 0) return t("dealsCommon.dueToday");
      if (days === 1) return t("dealsCommon.dueTomorrow");
      if (days > 1) return t("dealsCommon.dueInDays", { days: number.format(days) });
      if (days === -1) return t("dealsCommon.lateOneDay");
      return t("dealsCommon.lateDays", { days: number.format(-days) });
    };
    const isLate = (dueDate: string) => daysBetween(today, dueDate) < 0;
    const fileSize = (bytes: number) =>
      bytes >= 1024 * 1024
        ? t("dealsCommon.sizeMb", { size: number.format(bytes / (1024 * 1024)) })
        : t("dealsCommon.sizeKb", { size: number.format(Math.max(1, Math.round(bytes / 1024))) });
    const count = (n: number) => number.format(n);
    return { today, day, dayLong, time, dayTime, relative, isLate, fileSize, count };
  }, [locale, t]);
}

/** Both sides' names in the reader's language. */
export function partyNames(deal: Pick<DealSummary, "brand" | "creator">, locale: Locale) {
  return {
    brand: textOf(deal.brand, "name", locale),
    creator: textOf(deal.creator, "displayName", locale),
  };
}
