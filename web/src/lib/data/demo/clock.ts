/**
 * The demo runs on a fixed clock so "due in 2 days", "overdue 3 days" and "stats 8 days old"
 * always read the same. Every timestamp in the demo carries Baghdad's +03:00 offset, so the
 * first ten characters of any of them are the local calendar day.
 */

export const DEMO_NOW = "2027-03-12T09:00:00+03:00";
export const DEMO_TODAY = DEMO_NOW.slice(0, 10);

const DAY_MS = 86_400_000;
const BAGHDAD_OFFSET_MS = 3 * 3_600_000;

/** `at("2027-03-06", "14:20")` -> a Baghdad-time ISO timestamp. */
export function at(day: string, time = "09:00"): string {
  return `${day}T${time}:00+03:00`;
}

/** The calendar day (`YYYY-MM-DD`) of a demo timestamp or day. */
export function dayOf(iso: string): string {
  return iso.slice(0, 10);
}

/** `YYYY-MM` */
export function monthOf(iso: string): string {
  return iso.slice(0, 7);
}

function dayNumber(day: string): number {
  const [y, m, d] = dayOf(day).split("-").map(Number);
  return Math.floor(Date.UTC(y, m - 1, d) / DAY_MS);
}

/** Whole days from `from` to `to`; negative when `to` is earlier. */
export function daysBetween(from: string, to: string): number {
  return dayNumber(to) - dayNumber(from);
}

export function addDays(day: string, days: number): string {
  return new Date((dayNumber(day) + days) * DAY_MS).toISOString().slice(0, 10);
}

/** A demo timestamp `minutes` after DEMO_NOW, in the same +03:00 shape as the seed. */
export function demoTimestamp(minutes: number): string {
  const ms = Date.parse(DEMO_NOW) + minutes * 60_000 + BAGHDAD_OFFSET_MS;
  return `${new Date(ms).toISOString().slice(0, 19)}+03:00`;
}

/** Hours between two timestamps. */
export function hoursBetween(from: string, to: string): number {
  return (Date.parse(to) - Date.parse(from)) / 3_600_000;
}

/** The six months ending with the demo month, oldest first: 2026-10 ... 2027-03. */
export function lastMonths(count: number, end: string = DEMO_TODAY): string[] {
  const [y, m] = end.split("-").map(Number);
  const months: string[] = [];
  for (let i = count - 1; i >= 0; i--) {
    const date = new Date(Date.UTC(y, m - 1 - i, 1));
    months.push(date.toISOString().slice(0, 7));
  }
  return months;
}
