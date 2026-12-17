import { api } from "@/lib/api/client";
import type { components } from "@/lib/api/schema";
import type { DataSource } from "../source";
import type { ReferenceItem, ReferenceLists } from "../types";
import { unwrap } from "./errors";

type Schemas = components["schemas"];

function toItems(items: Schemas["ReferenceItem"][] | undefined): ReferenceItem[] {
  return (items ?? []).map((item) => ({
    id: item.id ?? "",
    label: { en: item.label?.en ?? "", ar: item.label?.ar ?? "", ckb: item.label?.ckb ?? "" },
  }));
}

function toReferenceLists(view: Schemas["ReferenceView"]): ReferenceLists {
  return {
    niches: toItems(view.niches),
    industries: toItems(view.industries),
    cities: toItems(view.cities),
    languages: toItems(view.languages),
    countries: toItems(view.countries),
  };
}

let cached: Promise<ReferenceLists> | null = null;

export const reference: Partial<DataSource["reference"]> = {
  // Public and the same for everyone: fetched once per session, without the access token.
  lists() {
    if (!cached) {
      const pending = unwrap(api.GET("/api/v1/reference")).then(toReferenceLists);
      pending.catch(() => {
        if (cached === pending) cached = null;
      });
      cached = pending;
    }
    return cached;
  },
};
