import type { Locale } from "@/i18n/config";
import { DEMO_NOW, isDemoMode } from "@/lib/data";

const MINUTE_MS = 60_000;
const DAY_MS = 86_400_000;

/** The same tag the money formatter uses, so dates and amounts use the same digits. */
export function intlLocale(locale: Locale): string {
  return `${locale}-IQ`;
}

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
    return { kind: "minutes", text: new Intl.RelativeTimeFormat(intlLocale(locale), { style: "short" }).format(-minutes, "minute") };
  }
  const days = baghdadDay(now) - baghdadDay(then);
  if (days === 0) return { kind: "today" };
  if (days === 1) return { kind: "yesterday" };
  const sameYear = new Date(then).getUTCFullYear() === new Date(now).getUTCFullYear();
  return { kind: "date", text: formatDay(iso, locale, !sameYear) };
}

/** "9 Mar" (or "9 Mar 2026"), in Baghdad time. Takes a timestamp or a `YYYY-MM-DD` day. */
export function formatDay(iso: string, locale: Locale, withYear = false): string {
  const date = new Date(iso.length === 10 ? `${iso}T12:00:00+03:00` : iso);
  if (Number.isNaN(date.getTime())) return iso;
  return new Intl.DateTimeFormat(intlLocale(locale), {
    day: "numeric",
    month: "short",
    ...(withYear ? { year: "numeric" } : {}),
    timeZone: "Asia/Baghdad",
  }).format(date);
}

/** The full date and time, for a `title` on a relative time. */
export function formatDateTime(iso: string, locale: Locale): string {
  const date = new Date(iso);
  if (Number.isNaN(date.getTime())) return iso;
  return new Intl.DateTimeFormat(intlLocale(locale), { dateStyle: "medium", timeStyle: "short", timeZone: "Asia/Baghdad" }).format(date);
}

/** "2 months ago", "yesterday", "today": how long since something happened, in whole units. */
export function timeAgo(iso: string, locale: Locale, now: number = nowMs()): string {
  const then = Date.parse(iso);
  if (Number.isNaN(then)) return iso;
  const days = Math.max(baghdadDay(now) - baghdadDay(then), 0);
  const format = new Intl.RelativeTimeFormat(intlLocale(locale), { numeric: "auto" });
  if (days < 30) return format.format(-days, "day");
  if (days < 365) return format.format(-Math.floor(days / 30), "month");
  return format.format(-Math.floor(days / 365), "year");
}

/** A count in the page's digits, so it matches the dates and amounts next to it. */
export function formatCount(value: number, locale: Locale): string {
  return new Intl.NumberFormat(intlLocale(locale)).format(value);
}

/**
 * Wraps a name, title or amount that goes inside a sentence in Unicode isolates, so a Latin name
 * in an Arabic sentence (or the reverse) does not reorder the words around it.
 */
export function isolate(text: string): string {
  return `\u2068${text}\u2069`;
}
