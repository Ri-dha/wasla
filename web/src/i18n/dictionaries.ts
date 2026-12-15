import "server-only";
import type { Locale } from "./config";
import type base from "./dictionaries/en.json";
import type brand from "./dictionaries/areas/brand.en.json";
import type creator from "./dictionaries/areas/creator.en.json";
import type deals from "./dictionaries/areas/deals.en.json";
import type admin from "./dictionaries/areas/admin.en.json";
import type reports from "./dictionaries/areas/reports.en.json";
import type shell from "./dictionaries/areas/shell.en.json";

/**
 * Every string on the site: the shared base file plus one file per area of the site
 * (`dictionaries/areas/<area>.<locale>.json`), merged into one object of sections. Sections in an
 * area file start with the area's name (`brandCampaigns`, `dealsTerms`), so they never collide.
 * English is the source of the type; `dictionaries.test.ts` checks the other two languages match.
 */
export type Dictionary = typeof base & typeof brand & typeof creator & typeof deals & typeof admin & typeof reports & typeof shell;

type Part = { default: Record<string, Record<string, string>> };

const dictionaries: Record<Locale, () => Promise<Part>[]> = {
  ar: () => [
    import("./dictionaries/ar.json"),
    import("./dictionaries/areas/brand.ar.json"),
    import("./dictionaries/areas/creator.ar.json"),
    import("./dictionaries/areas/deals.ar.json"),
    import("./dictionaries/areas/admin.ar.json"),
    import("./dictionaries/areas/reports.ar.json"),
    import("./dictionaries/areas/shell.ar.json"),
  ],
  ckb: () => [
    import("./dictionaries/ckb.json"),
    import("./dictionaries/areas/brand.ckb.json"),
    import("./dictionaries/areas/creator.ckb.json"),
    import("./dictionaries/areas/deals.ckb.json"),
    import("./dictionaries/areas/admin.ckb.json"),
    import("./dictionaries/areas/reports.ckb.json"),
    import("./dictionaries/areas/shell.ckb.json"),
  ],
  en: () => [
    import("./dictionaries/en.json"),
    import("./dictionaries/areas/brand.en.json"),
    import("./dictionaries/areas/creator.en.json"),
    import("./dictionaries/areas/deals.en.json"),
    import("./dictionaries/areas/admin.en.json"),
    import("./dictionaries/areas/reports.en.json"),
    import("./dictionaries/areas/shell.en.json"),
  ],
};

export async function getDictionary(locale: Locale): Promise<Dictionary> {
  const parts = await Promise.all(dictionaries[locale]());
  return Object.assign({}, ...parts.map((part) => part.default)) as Dictionary;
}
