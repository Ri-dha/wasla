import { existsSync, readFileSync } from "node:fs";
import { join } from "node:path";
import { describe, expect, it } from "vitest";
import { deletedAccountName } from "./deletedAccount";

/**
 * Guards the translations: every locale must have exactly the sections and keys English has, in
 * the base file and in every area file. A failure lists what to fix, file by file.
 */
const dir = join(process.cwd(), "src/i18n/dictionaries");
const locales = ["en", "ar", "ckb"] as const;
const areas = ["brand", "creator", "deals", "admin", "reports", "shell"] as const;
const groups = ["base", ...areas] as const;
type Group = (typeof groups)[number];

function fileOf(group: Group, locale: string): string {
  return group === "base" ? `${locale}.json` : `areas/${group}.${locale}.json`;
}

function load(file: string): Record<string, unknown> | null {
  const path = join(dir, file);
  if (!existsSync(path)) return null;
  return JSON.parse(readFileSync(path, "utf8")) as Record<string, unknown>;
}

function isSection(value: unknown): value is Record<string, unknown> {
  return typeof value === "object" && value !== null && !Array.isArray(value);
}

/** "section.key" for every string in a dictionary file. */
function keysOf(dictionary: Record<string, unknown>): string[] {
  return Object.entries(dictionary).flatMap(([section, entries]) =>
    isSection(entries) ? Object.keys(entries).map((key) => `${section}.${key}`) : [],
  );
}

describe("dictionaries", () => {
  it("every locale has the same sections and keys as English, in every file", () => {
    const problems: string[] = [];
    for (const group of groups) {
      const english = load(fileOf(group, "en"));
      if (!english) {
        problems.push(`${fileOf(group, "en")}: file is missing`);
        continue;
      }
      const expected = keysOf(english);
      for (const locale of locales) {
        if (locale === "en") continue;
        const file = fileOf(group, locale);
        const other = load(file);
        if (!other) {
          problems.push(`${file}: file is missing`);
          continue;
        }
        const actual = new Set(keysOf(other));
        const missing = expected.filter((key) => !actual.delete(key));
        if (missing.length) problems.push(`${file}: missing ${missing.join(", ")}`);
        if (actual.size) problems.push(`${file}: not in ${fileOf(group, "en")}: ${[...actual].join(", ")}`);
      }
    }
    expect(problems, `\n${problems.join("\n")}\n`).toEqual([]);
  });

  it("every file is sections of non-empty strings, with one-dot keys", () => {
    const problems: string[] = [];
    for (const group of groups) {
      for (const locale of locales) {
        const file = fileOf(group, locale);
        for (const [section, entries] of Object.entries(load(file) ?? {})) {
          if (section.includes(".")) problems.push(`${file}: section "${section}" has a dot in its name`);
          if (!isSection(entries)) {
            problems.push(`${file}: "${section}" must be an object of strings`);
            continue;
          }
          for (const [key, text] of Object.entries(entries)) {
            if (key.includes(".")) problems.push(`${file}: key "${section}.${key}" has a dot in its name`);
            if (typeof text !== "string" || text.trim() === "") problems.push(`${file}: "${section}.${key}" must be a non-empty string`);
          }
        }
      }
    }
    expect(problems, `\n${problems.join("\n")}\n`).toEqual([]);
  });

  it("sections in an area file start with the area's name and exist in one file only", () => {
    const problems: string[] = [];
    const owner = new Map<string, string>();
    for (const group of groups) {
      const file = fileOf(group, "en");
      for (const section of Object.keys(load(file) ?? {})) {
        if (group !== "base" && !(section.startsWith(group) && section.length > group.length)) {
          problems.push(`${file}: section "${section}" must start with "${group}" (for example "${group}Common")`);
        }
        const first = owner.get(section);
        if (first) problems.push(`${file}: section "${section}" is already in ${first}`);
        else owner.set(section, file);
      }
    }
    expect(problems, `\n${problems.join("\n")}\n`).toEqual([]);
  });

  it("the name shown for a deleted account is the dictionaries' own (THE-38)", () => {
    for (const locale of locales) {
      expect((load(fileOf("base", locale)) as Record<string, Record<string, string>>).common.deletedAccount, locale).toBe(deletedAccountName[locale]);
    }
  });
});
