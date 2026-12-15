import type { Locale } from "@/i18n/config";

/**
 * One place for how Wasla writes dates, numbers and money, so every page reads the same.
 *
 * - English: day first ("12 Mar"), 24-hour clock, Latin digits.
 * - Arabic: `ar-IQ` (Arabic-Indic digits, Iraqi month names).
 * - Kurdish Sorani: written here, never by `Intl`. Browsers mostly ship no `ckb` data and fall
 *   back to English without saying so, while Node does have it, so the server and the browser
 *   would print different text for the same page (a hydration error) and the visitor would see
 *   English dates on a Kurdish page. Where `ckb` data exists it is also thin ("١٫٦M", "-٣ d").
 *   The output below does not depend on what the runtime knows about `ckb`.
 *
 * Everything is shown on the Baghdad clock.
 */

const TIME_ZONE = "Asia/Baghdad";
/** Baghdad is UTC+3 all year (no daylight saving since 2008). */
const BAGHDAD_OFFSET_MS = 3 * 3_600_000;

const EN_DATE = "en-GB";
const EN_NUMBER = "en-US";
const AR = "ar-IQ";

export type DateStyle =
  /** 12 Mar */
  | "day"
  /** 12 Mar 2027 */
  | "dayYear"
  /** 12 Mar, 14:20 */
  | "dayTime"
  /** 12 Mar 2027, 14:20 */
  | "dayYearTime"
  /** 12 March */
  | "dayLong"
  /** 12 March 2027 */
  | "dayLongYear"
  /** March */
  | "month"
  /** Mar */
  | "monthShort"
  /** Mar 2027 */
  | "monthYear"
  /** 14:20 */
  | "time";

const DATE_OPTIONS: Record<DateStyle, Intl.DateTimeFormatOptions> = {
  day: { day: "numeric", month: "short" },
  dayYear: { day: "numeric", month: "short", year: "numeric" },
  dayTime: { day: "numeric", month: "short", hour: "2-digit", minute: "2-digit", hourCycle: "h23" },
  dayYearTime: { day: "numeric", month: "short", year: "numeric", hour: "2-digit", minute: "2-digit", hourCycle: "h23" },
  dayLong: { day: "numeric", month: "long" },
  dayLongYear: { day: "numeric", month: "long", year: "numeric" },
  month: { month: "long" },
  monthShort: { month: "short" },
  monthYear: { month: "short", year: "numeric" },
  time: { hour: "2-digit", minute: "2-digit", hourCycle: "h23" },
};

/** The months as Sorani speakers in Iraq name them (the same calendar the Arabic pages use). */
const CKB_MONTHS = [
  "کانوونی دووەم",
  "شوبات",
  "ئازار",
  "نیسان",
  "ئایار",
  "حوزەیران",
  "تەممووز",
  "ئاب",
  "ئەیلوول",
  "تشرینی یەکەم",
  "تشرینی دووەم",
  "کانوونی یەکەم",
];

const ARABIC_INDIC = "٠١٢٣٤٥٦٧٨٩";

/** Latin digits and separators to the Arabic-Indic ones the Arabic pages show: "1,234.5" -> "١٬٢٣٤٫٥". */
function arabicDigits(text: string): string {
  return text.replace(/[0-9.,]/g, (ch) => (ch === "," ? "٬" : ch === "." ? "٫" : ARABIC_INDIC[Number(ch)]));
}

const cache = new Map<string, Intl.DateTimeFormat | Intl.NumberFormat>();

function dateFormat(tag: string, style: DateStyle): Intl.DateTimeFormat {
  const key = `d|${tag}|${style}`;
  let format = cache.get(key) as Intl.DateTimeFormat | undefined;
  if (!format) {
    format = new Intl.DateTimeFormat(tag, { timeZone: TIME_ZONE, ...DATE_OPTIONS[style] });
    cache.set(key, format);
  }
  return format;
}

function numberFormat(tag: string, options: Intl.NumberFormatOptions): Intl.NumberFormat {
  const key = `n|${tag}|${JSON.stringify(options)}`;
  let format = cache.get(key) as Intl.NumberFormat | undefined;
  if (!format) {
    format = new Intl.NumberFormat(tag, options);
    cache.set(key, format);
  }
  return format;
}

/**
 * A timestamp, a calendar day (`YYYY-MM-DD`) or a month (`YYYY-MM`) as a moment inside that day
 * in Baghdad, so a day never slips to the one before.
 */
function toDate(value: string | Date): Date {
  if (value instanceof Date) return value;
  if (/^\d{4}-\d{2}$/.test(value)) return new Date(`${value}-15T12:00:00+03:00`);
  if (/^\d{4}-\d{2}-\d{2}$/.test(value)) return new Date(`${value}T12:00:00+03:00`);
  return new Date(value);
}

function ckbDate(date: Date, style: DateStyle): string {
  const local = new Date(date.getTime() + BAGHDAD_OFFSET_MS);
  const day = arabicDigits(String(local.getUTCDate()));
  const month = CKB_MONTHS[local.getUTCMonth()];
  const year = arabicDigits(String(local.getUTCFullYear()));
  const pad = (n: number) => String(n).padStart(2, "0");
  const time = arabicDigits(`${pad(local.getUTCHours())}:${pad(local.getUTCMinutes())}`);
  switch (style) {
    case "day":
    case "dayLong":
      return `${day}ی ${month}`;
    case "dayYear":
    case "dayLongYear":
      return `${day}ی ${month}ی ${year}`;
    case "dayTime":
      return `${day}ی ${month}، ${time}`;
    case "dayYearTime":
      return `${day}ی ${month}ی ${year}، ${time}`;
    case "month":
    case "monthShort":
      return month;
    case "monthYear":
      return `${month}ی ${year}`;
    case "time":
      return time;
  }
}

/**
 * A date in the page's language. `value` is a timestamp, a calendar day (`YYYY-MM-DD`), a month
 * (`YYYY-MM`) or a Date. Something that is not a date comes back unchanged.
 */
export function formatDate(value: string | Date, locale: Locale, style: DateStyle = "day"): string {
  const date = toDate(value);
  if (Number.isNaN(date.getTime())) return String(value);
  if (locale === "ckb") return ckbDate(date, style);
  return dateFormat(locale === "en" ? EN_DATE : AR, style).format(date);
}

export interface NumberStyle {
  /** Most digits after the decimal point (three when not given, one for compact numbers). */
  maximumFractionDigits?: number;
  minimumFractionDigits?: number;
  /** 1.6M, 41K */
  compact?: boolean;
  /** Always show the sign: +5,100 */
  signed?: boolean;
}

const CKB_COMPACT: [number, string][] = [
  [1e9, "ملیار"],
  [1e6, "ملیۆن"],
  [1e3, "هەزار"],
];

function ckbNumber(value: number, style: NumberStyle): string {
  const { compact, signed, ...digits } = style;
  const sign = value < 0 ? "-" : signed && value > 0 ? "+" : "";
  const size = Math.abs(value);
  if (compact) {
    for (const [unit, word] of CKB_COMPACT) {
      // Round first, so 999,950 reads "١ ملیۆن" and not "١٬٠٠٠ هەزار".
      const scaled = Number((size / unit).toFixed(digits.maximumFractionDigits ?? 1));
      if (scaled >= 1) {
        return `${sign}${arabicDigits(numberFormat(EN_NUMBER, { maximumFractionDigits: 1, ...digits }).format(scaled))} ${word}`;
      }
    }
  }
  return sign + arabicDigits(numberFormat(EN_NUMBER, digits).format(size));
}

/** A number in the page's digits: "1,234", "١٬٢٣٤". */
export function formatNumber(value: number, locale: Locale, style: NumberStyle = {}): string {
  if (locale === "ckb") return ckbNumber(value, style);
  const { compact, signed, ...digits } = style;
  return numberFormat(locale === "en" ? EN_NUMBER : AR, {
    ...digits,
    ...(compact ? { notation: "compact", maximumFractionDigits: digits.maximumFractionDigits ?? 1 } : {}),
    ...(signed ? { signDisplay: "always" } : {}),
  }).format(value);
}

/**
 * A percentage. `value` is already in percent: `6.8` -> "6.8%". One decimal place at most by
 * default; pass `fractionDigits` to always show that many ("6.0%").
 */
export function formatPercent(value: number, locale: Locale, fractionDigits?: number): string {
  const digits = fractionDigits === undefined ? { maximumFractionDigits: 1 } : { minimumFractionDigits: fractionDigits, maximumFractionDigits: fractionDigits };
  if (locale === "ckb") return `${ckbNumber(value, digits)}٪`;
  return numberFormat(locale === "en" ? EN_NUMBER : AR, { style: "percent", ...digits }).format(value / 100);
}

export type RelativeUnit = "minute" | "day" | "month" | "year";

const CKB_UNITS: Record<RelativeUnit, string> = { minute: "خولەک", day: "ڕۆژ", month: "مانگ", year: "ساڵ" };
const CKB_NEAR: Partial<Record<RelativeUnit, Record<string, string>>> = {
  day: { "-1": "دوێنێ", "0": "ئەمڕۆ", "1": "سبەی" },
  month: { "-1": "مانگی ڕابردوو", "0": "ئەم مانگە", "1": "مانگی داهاتوو" },
  year: { "-1": "پار", "0": "ئەمساڵ", "1": "ساڵی داهاتوو" },
};

/** "3 days ago", "in 2 months", "yesterday": `value` is negative for the past. */
export function formatRelative(value: number, unit: RelativeUnit, locale: Locale): string {
  if (locale === "ckb") {
    const near = CKB_NEAR[unit]?.[String(value)];
    if (near) return near;
    const count = `${ckbNumber(Math.abs(value), {})} ${CKB_UNITS[unit]}`;
    return value < 0 ? `${count} لەمەوپێش` : `${count}ی تر`;
  }
  // "numeric: auto" gives "yesterday"; minutes always read as a number ("20 minutes ago").
  return new Intl.RelativeTimeFormat(locale === "en" ? EN_DATE : AR, { numeric: unit === "minute" ? "always" : "auto" }).format(value, unit);
}

/** "today", "yesterday", "3 days ago", "tomorrow", "in 2 days": `days` is negative for the past. */
export function formatRelativeDays(days: number, locale: Locale): string {
  return formatRelative(days, "day", locale);
}

/** "a, b and c" (`and`) or "a, b, c" (`commas`) with the page's separators. */
export function formatList(items: string[], locale: Locale, type: "and" | "commas" = "and"): string {
  if (locale === "ckb") {
    if (type === "commas" || items.length < 2) return items.join("، ");
    return `${items.slice(0, -1).join("، ")} و ${items[items.length - 1]}`;
  }
  const tag = locale === "en" ? EN_DATE : AR;
  return new Intl.ListFormat(tag, type === "and" ? { style: "long", type: "conjunction" } : { style: "short", type: "unit" }).format(items);
}

/**
 * The dinar the way the Arabic pages write it ("د.ع.", with a mark that keeps the full stop on the
 * right side of the letters). Kurdish uses the same abbreviation.
 */
const CKB_DINAR = "د.ع.‏";

/**
 * Wasla stores money as whole Iraqi dinars (IQD has no minor unit in practice), so amounts are
 * integers and are shown without decimals: "IQD 750,000", "٧٥٠٬٠٠٠ د.ع.".
 */
export function formatIqd(amount: number, locale: Locale, style: { compact?: boolean } = {}): string {
  if (locale === "ckb") return `${ckbNumber(amount, { compact: style.compact, maximumFractionDigits: style.compact ? 1 : 0 })} ${CKB_DINAR}`;
  return numberFormat(locale === "en" ? EN_NUMBER : AR, {
    style: "currency",
    currency: "IQD",
    ...(style.compact ? { notation: "compact", maximumFractionDigits: 1 } : { maximumFractionDigits: 0, minimumFractionDigits: 0 }),
  }).format(amount);
}

/** "IQD 500,000 – 1,500,000"; one amount when both ends are the same. */
export function formatIqdRange(min: number, max: number, locale: Locale): string {
  if (min === max) return formatIqd(min, locale);
  if (locale === "ckb") return `${ckbNumber(min, {})} – ${ckbNumber(max, {})} ${CKB_DINAR}`;
  return numberFormat(locale === "en" ? EN_NUMBER : AR, { style: "currency", currency: "IQD", maximumFractionDigits: 0, minimumFractionDigits: 0 }).formatRange(min, max);
}
