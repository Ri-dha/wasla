import type { Locale } from "@/i18n/config";
import { DEMO_NOW, isDemoMode } from "@/lib/data";
import { formatDate, formatNumber, formatRelative } from "@/lib/format";

const MINUTE_MS = 60_000;
const DAY_MS = 86_400_000;

/** "Now" for relative times: the demo's fixed clock in demo mode, the real clock otherwise. */
export function nowMs(): number {
  return isDemoMode ? Date.parse(DEMO_NOW) : Date.now();
}

/** The calendar day in Baghdad, as a day number, so "today" and "yesterday" match what users see. */
function baghdadDay(ms: number): number {
  return Math.floor((ms + 3 * 3_600_000) / DAY_MS);
}

export type RelativeTime =
  | { kind: "now" }
  | { kind: "minutes"; text: string }
  | { kind: "today" }
  | { kind: "yesterday" }
  | { kind: "date"; text: string };

/** How a notice's time reads: "20 minutes ago", today, yesterday, then a short date. */
export function relativeTime(iso: string, locale: Locale, now: number = nowMs()): RelativeTime {
  const then = Date.parse(iso);
  const minutes = Math.floor((now - then) / MINUTE_MS);
  if (minutes < 1 && minutes > -5) return { kind: "now" };
  if (minutes >= 1 && minutes < 60) {
    return { kind: "minutes", text: formatRelative(-minutes, "minute", locale) };
  }
  const days = baghdadDay(now) - baghdadDay(then);
  if (days === 0) return { kind: "today" };
  if (days === 1) return { kind: "yesterday" };
  const sameYear = new Date(then).getUTCFullYear() === new Date(now).getUTCFullYear();
  return { kind: "date", text: formatDay(iso, locale, !sameYear) };
}

/** "9 Mar" (or "9 Mar 2026"), in Baghdad time. Takes a timestamp or a `YYYY-MM-DD` day. */
export function formatDay(iso: string, locale: Locale, withYear = false): string {
  return formatDate(iso, locale, withYear ? "dayYear" : "day");
}

/** The full date and time, for a `title` on a relative time. */
export function formatDateTime(iso: string, locale: Locale): string {
  return formatDate(iso, locale, "dayYearTime");
}

/** "2 months ago", "yesterday", "today": how long since something happened, in whole units. */
export function timeAgo(iso: string, locale: Locale, now: number = nowMs()): string {
  const then = Date.parse(iso);
  if (Number.isNaN(then)) return iso;
  const days = Math.max(baghdadDay(now) - baghdadDay(then), 0);
  if (days < 30) return formatRelative(-days, "day", locale);
  if (days < 365) return formatRelative(-Math.floor(days / 30), "month", locale);
  return formatRelative(-Math.floor(days / 365), "year", locale);
}

/** A count in the page's digits, so it matches the dates and amounts next to it. */
export function formatCount(value: number, locale: Locale): string {
  return formatNumber(value, locale);
}

/**
 * Wraps a name, title or amount that goes inside a sentence in Unicode isolates, so a Latin name
 * in an Arabic sentence (or the reverse) does not reorder the words around it.
 */
export function isolate(text: string): string {
  return `\u2068${text}\u2069`;
}
