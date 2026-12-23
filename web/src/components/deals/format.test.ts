import { afterEach, describe, expect, it, vi } from "vitest";
import { daysBetween, todayIso } from "./format";

describe("deal pages: today", () => {
  afterEach(() => vi.useRealTimers());

  it("THE-19: is the calendar day in Baghdad, so a date is late from Baghdad's midnight", () => {
    vi.useFakeTimers();
    // 00:30 on 13 March in Baghdad; still the 12th in UTC and anywhere west of it.
    vi.setSystemTime(new Date("2027-03-12T21:30:00Z"));
    expect(todayIso()).toBe("2027-03-13");
    expect(daysBetween(todayIso(), "2027-03-12")).toBe(-1);

    vi.setSystemTime(new Date("2027-03-12T20:30:00Z"));
    expect(todayIso()).toBe("2027-03-12");
    expect(daysBetween(todayIso(), "2027-03-12")).toBe(0);
  });
});
