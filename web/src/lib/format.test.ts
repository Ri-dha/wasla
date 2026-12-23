import { afterEach, describe, expect, it, vi } from "vitest";
import { baghdadToday, formatDate, formatIqd, formatIqdRange, formatList, formatNumber, formatPercent, formatRelative, formatRelativeDays } from "./format";

const DAY = "2027-03-12";
const MOMENT = "2027-03-12T14:20:00+03:00";
/** Intl puts non-breaking and narrow spaces and direction marks in its output; compare without them. */
const plain = (text: string) => text.replace(/[  ]/g, " ").replace(/[‎‏؜]/g, "");

describe("formatDate", () => {
  it("writes English dates day first, on a 24-hour clock", () => {
    expect(formatDate(DAY, "en")).toBe("12 Mar");
    expect(formatDate(DAY, "en", "dayYear")).toBe("12 Mar 2027");
    expect(formatDate(MOMENT, "en", "dayTime")).toBe("12 Mar, 14:20");
    expect(formatDate(MOMENT, "en", "dayYearTime")).toBe("12 Mar 2027, 14:20");
    expect(formatDate(DAY, "en", "dayLongYear")).toBe("12 March 2027");
    expect(formatDate(DAY, "en", "month")).toBe("March");
    expect(formatDate("2027-03", "en", "monthYear")).toBe("Mar 2027");
    expect(formatDate(MOMENT, "en", "time")).toBe("14:20");
  });

  it("writes Arabic dates with ar-IQ digits and month names", () => {
    expect(formatDate(DAY, "ar")).toBe("١٢ آذار");
    expect(formatDate(DAY, "ar", "dayYear")).toBe("١٢ آذار ٢٠٢٧");
    expect(plain(formatDate(MOMENT, "ar", "dayTime"))).toBe("١٢ آذار، ١٤:٢٠");
    expect(formatDate(DAY, "ar", "month")).toBe("آذار");
  });

  it("writes Kurdish dates itself", () => {
    expect(formatDate(DAY, "ckb")).toBe("١٢ی ئازار");
    expect(formatDate(DAY, "ckb", "dayYear")).toBe("١٢ی ئازاری ٢٠٢٧");
    expect(formatDate(MOMENT, "ckb", "dayTime")).toBe("١٢ی ئازار، ١٤:٢٠");
    expect(formatDate(DAY, "ckb", "month")).toBe("ئازار");
    expect(formatDate("2026-12", "ckb", "monthYear")).toBe("کانوونی یەکەمی ٢٠٢٦");
    expect(formatDate(MOMENT, "ckb", "time")).toBe("١٤:٢٠");
  });

  it("uses the Baghdad day, whatever zone the timestamp is written in", () => {
    // 22:30 UTC on the 11th is 01:30 on the 12th in Baghdad.
    expect(formatDate("2027-03-11T22:30:00Z", "en")).toBe("12 Mar");
    expect(formatDate("2027-03-11T22:30:00Z", "ckb", "dayTime")).toBe("١٢ی ئازار، ٠١:٣٠");
  });

  it("THE-19: today is the Baghdad day, not the browser's or UTC's", () => {
    // 21:30 UTC on the 11th is already the 12th in Baghdad; 20:59 UTC is still the 11th.
    expect(baghdadToday(new Date("2027-03-11T21:30:00Z"))).toBe("2027-03-12");
    expect(baghdadToday(new Date("2027-03-11T20:59:59Z"))).toBe("2027-03-11");
    // The same moment written in a zone that is already on the 12th, or still on the 10th.
    expect(baghdadToday(new Date("2027-03-12T04:00:00+10:00"))).toBe("2027-03-11");
    expect(baghdadToday(new Date("2027-03-10T23:00:00-08:00"))).toBe("2027-03-11");
    expect(baghdadToday(new Date("2026-12-31T21:00:00Z"))).toBe("2027-01-01");
  });

  it("gives back what is not a date", () => {
    expect(formatDate("soon", "en")).toBe("soon");
    expect(formatDate("soon", "ckb")).toBe("soon");
  });
});

describe("formatNumber and formatPercent", () => {
  it("formats in each language's digits", () => {
    expect(formatNumber(1234567, "en")).toBe("1,234,567");
    expect(formatNumber(1234567, "ar")).toBe("١٬٢٣٤٬٥٦٧");
    expect(formatNumber(1234567, "ckb")).toBe("١٬٢٣٤٬٥٦٧");
    expect(formatNumber(2.46, "ckb", { maximumFractionDigits: 1 })).toBe("٢٫٥");
  });

  it("shortens large numbers", () => {
    expect(formatNumber(1_600_000, "en", { compact: true })).toBe("1.6M");
    expect(formatNumber(41_000, "en", { compact: true })).toBe("41K");
    expect(plain(formatNumber(1_600_000, "ar", { compact: true }))).toBe("١٫٦ مليون");
    expect(formatNumber(1_600_000, "ckb", { compact: true })).toBe("١٫٦ ملیۆن");
    expect(formatNumber(41_000, "ckb", { compact: true })).toBe("٤١ هەزار");
    expect(formatNumber(999_950, "ckb", { compact: true })).toBe("١ ملیۆن");
    expect(formatNumber(950, "ckb", { compact: true })).toBe("٩٥٠");
  });

  it("shows the sign when asked", () => {
    expect(formatNumber(5100, "en", { signed: true })).toBe("+5,100");
    expect(formatNumber(5100, "ckb", { signed: true })).toBe("+٥٬١٠٠");
    expect(formatNumber(-5100, "ckb", { signed: true })).toBe("-٥٬١٠٠");
  });

  it("formats percentages given in percent", () => {
    expect(formatPercent(6.8, "en")).toBe("6.8%");
    expect(formatPercent(6, "en", 1)).toBe("6.0%");
    expect(plain(formatPercent(6.8, "ar"))).toBe("٦٫٨٪");
    expect(formatPercent(6.8, "ckb")).toBe("٦٫٨٪");
    expect(formatPercent(6, "ckb", 1)).toBe("٦٫٠٪");
  });
});

describe("formatRelativeDays", () => {
  it("reads naturally in English", () => {
    expect(formatRelativeDays(0, "en")).toBe("today");
    expect(formatRelativeDays(-1, "en")).toBe("yesterday");
    expect(formatRelativeDays(-3, "en")).toBe("3 days ago");
    expect(formatRelativeDays(2, "en")).toBe("in 2 days");
  });

  it("reads naturally in Arabic", () => {
    expect(formatRelativeDays(0, "ar")).toBe("اليوم");
    expect(formatRelativeDays(-1, "ar")).toBe("أمس");
    expect(formatRelativeDays(-3, "ar")).toBe("قبل ٣ أيام");
  });

  it("is written in Kurdish", () => {
    expect(formatRelativeDays(0, "ckb")).toBe("ئەمڕۆ");
    expect(formatRelativeDays(-1, "ckb")).toBe("دوێنێ");
    expect(formatRelativeDays(1, "ckb")).toBe("سبەی");
    expect(formatRelativeDays(-3, "ckb")).toBe("٣ ڕۆژ لەمەوپێش");
    expect(formatRelativeDays(2, "ckb")).toBe("٢ ڕۆژی تر");
    expect(formatRelative(-20, "minute", "ckb")).toBe("٢٠ خولەک لەمەوپێش");
    expect(formatRelative(-2, "month", "ckb")).toBe("٢ مانگ لەمەوپێش");
    expect(formatRelative(-20, "minute", "en")).toBe("20 minutes ago");
  });
});

describe("formatList", () => {
  it("joins with the language's separators", () => {
    expect(formatList(["price", "due date", "rights"], "en")).toBe("price, due date and rights");
    expect(formatList(["a", "b"], "en", "commas")).toBe("a, b");
    expect(formatList(["أ", "ب", "ج"], "ar")).toBe("أ وب وج");
    expect(formatList(["نرخ", "وادە", "ماف"], "ckb")).toBe("نرخ، وادە و ماف");
    expect(formatList(["نرخ", "وادە"], "ckb", "commas")).toBe("نرخ، وادە");
    expect(formatList(["نرخ"], "ckb")).toBe("نرخ");
  });
});

describe("formatIqd", () => {
  it("shows whole dinars", () => {
    expect(plain(formatIqd(750_000, "en"))).toBe("IQD 750,000");
    expect(plain(formatIqd(750_000, "ar"))).toBe("٧٥٠٬٠٠٠ د.ع.");
    expect(plain(formatIqd(750_000, "ckb"))).toBe("٧٥٠٬٠٠٠ د.ع.");
  });

  it("writes Kurdish amounts the way the Arabic page does", () => {
    // Arabic starts with a direction mark that Kurdish does not need; the rest is the same text.
    expect(formatIqd(750_000, "ckb")).toBe(formatIqd(750_000, "ar").replace(/^‏/, ""));
  });

  it("shortens and ranges", () => {
    expect(plain(formatIqd(1_500_000, "en", { compact: true }))).toBe("IQD 1.5M");
    expect(plain(formatIqd(1_500_000, "ckb", { compact: true }))).toBe("١٫٥ ملیۆن د.ع.");
    expect(plain(formatIqdRange(500_000, 1_500_000, "en"))).toMatch(/^IQD 500,000\s?–\s?1,500,000$/);
    expect(plain(formatIqdRange(500_000, 1_500_000, "ckb"))).toBe("٥٠٠٬٠٠٠ – ١٬٥٠٠٬٠٠٠ د.ع.");
    expect(formatIqdRange(500_000, 500_000, "ckb")).toBe(formatIqd(500_000, "ckb"));
  });
});

describe("Kurdish without ckb data in the runtime", () => {
  afterEach(() => vi.restoreAllMocks());

  /** What a browser with no Kurdish data does: any `ckb` request quietly becomes English. */
  function dropCkbData() {
    const fallBack = (tag: unknown) => (typeof tag === "string" && tag.startsWith("ckb") ? "en-US" : (tag as string));
    for (const name of ["DateTimeFormat", "NumberFormat", "RelativeTimeFormat", "ListFormat"] as const) {
      const Real = Intl[name] as unknown as new (tag?: unknown, options?: unknown) => object;
      vi.spyOn(Intl, name).mockImplementation(function (tag?: unknown, options?: unknown) {
        return new Real(fallBack(tag), options);
      } as never);
      (Intl[name] as unknown as { supportedLocalesOf: (tags: string[]) => string[] }).supportedLocalesOf = (tags) =>
        [tags].flat().filter((tag) => !tag.startsWith("ckb"));
    }
  }

  it("gives the same Kurdish output as with the data", () => {
    const sample = () => [
      formatDate(DAY, "ckb"),
      formatDate(DAY, "ckb", "dayYear"),
      formatDate(MOMENT, "ckb", "dayTime"),
      formatDate(DAY, "ckb", "month"),
      formatNumber(1234567, "ckb"),
      formatNumber(1_600_000, "ckb", { compact: true }),
      formatPercent(6.8, "ckb"),
      formatRelativeDays(-3, "ckb"),
      formatList(["نرخ", "وادە", "ماف"], "ckb"),
      formatIqd(750_000, "ckb"),
      formatIqdRange(500_000, 1_500_000, "ckb"),
    ];
    const withData = sample();
    dropCkbData();
    expect(Intl.DateTimeFormat.supportedLocalesOf(["ckb-IQ"])).toEqual([]);
    expect(sample()).toEqual(withData);
    expect(withData[0]).toBe("١٢ی ئازار");
    expect(withData.join(" ")).not.toMatch(/[A-Za-z0-9]/);
  });

  it("never asks Intl for ckb", () => {
    const asked: unknown[] = [];
    for (const name of ["DateTimeFormat", "NumberFormat", "RelativeTimeFormat", "ListFormat"] as const) {
      const Real = Intl[name] as unknown as new (tag?: unknown, options?: unknown) => object;
      vi.spyOn(Intl, name).mockImplementation(function (tag?: unknown, options?: unknown) {
        asked.push(tag);
        return new Real(tag, options);
      } as never);
    }
    formatDate("2027-07-01", "ckb", "dayLongYear");
    formatNumber(12.5, "ckb", { maximumFractionDigits: 2 });
    formatPercent(12.34, "ckb", 2);
    formatRelative(-5, "year", "ckb");
    formatIqd(1234, "ckb");
    expect(asked.filter((tag) => String(tag).startsWith("ckb"))).toEqual([]);
  });
});
