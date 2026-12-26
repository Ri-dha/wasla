import type { components } from "@/lib/api/schema";
import { deletedName } from "@/i18n/deletedAccount";
import type { BrandProfile, BrandProfileInput, BrandRef } from "../types";
import { toFileRef } from "./mappers";

type Schemas = components["schemas"];

export function toBrandProfile(view: Schemas["BrandProfileView"]): BrandProfile {
  return {
    id: view.id ?? "",
    userId: view.userId ?? "",
    name: view.name ?? "",
    contactName: view.contactName ?? "",
    logo: view.logo ? toFileRef(view.logo) : null,
    website: view.website ?? "",
    industryId: view.industryId ?? "",
    country: view.country ?? "",
    cityId: view.cityId ?? "",
    description: view.description ?? "",
    createdAt: view.createdAt ?? "",
    ...(view.deleted && !view.name ? deletedName("name") : {}),
  };
}

export function toBrandRef(view: Schemas["BrandRefView"]): BrandRef {
  return {
    id: view.id ?? "",
    userId: view.userId ?? "",
    name: view.name ?? "",
    logo: view.logo ? toFileRef(view.logo) : null,
    cityId: view.cityId ?? "",
    industryId: view.industryId ?? "",
    website: view.website ?? "",
    // A deal keeps the name the brand had; anywhere else a deleted account has none.
    ...(view.deleted && !view.name ? deletedName("name") : {}),
  };
}

export function toBrandProfileRequest(input: BrandProfileInput): Schemas["BrandProfileRequest"] {
  return {
    name: input.name,
    logoFileId: input.logo?.id,
    website: input.website,
    industryId: input.industryId,
    country: input.country,
    cityId: input.cityId,
    description: input.description,
  };
}
