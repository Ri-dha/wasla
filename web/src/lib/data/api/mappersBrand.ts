import type { components } from "@/lib/api/schema";
import type { BrandProfile, BrandProfileInput } from "../types";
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
