import type { components } from "@/lib/api/schema";
import type { CreatorCard, CreatorProfile, CreatorProfileInput, CreatorProfileView, ProfileCompleteness, RateCard, RateCardInput } from "../types";
import { toFileRef } from "./mappers";
import { toCardAccount, toSocialAccountView } from "./mappersSocial";

type Schemas = components["schemas"];

export function toRateCard(rate: Schemas["CreatorRateCardView"]): RateCard {
  return {
    id: rate.id ?? "",
    creatorId: rate.creatorId ?? "",
    platform: rate.platform ?? "instagram",
    format: rate.format ?? "post",
    price: rate.price ?? 0,
    quantity: rate.quantity ?? 1,
  };
}

function toCreatorProfile(profile: Schemas["CreatorDetails"]): CreatorProfile {
  return {
    id: profile.id ?? "",
    userId: profile.userId ?? "",
    displayName: profile.displayName ?? "",
    personName: profile.personName ?? "",
    photo: profile.photo ? toFileRef(profile.photo) : null,
    bio: profile.bio ?? "",
    nicheIds: profile.nicheIds ?? [],
    country: profile.country ?? "IQ",
    cityId: profile.cityId ?? "",
    languageIds: profile.languageIds ?? [],
    publicHandle: profile.publicHandle ?? "",
    publicProfileEnabled: profile.publicProfileEnabled ?? false,
    createdAt: profile.createdAt ?? "",
  };
}

export function toCreatorCard(view: Schemas["CreatorCardView"]): CreatorCard {
  const rate = view.startingRate;
  return {
    id: view.id ?? "",
    displayName: view.displayName ?? "",
    publicHandle: view.publicHandle ?? null,
    photo: view.photo ? toFileRef(view.photo) : null,
    nicheIds: view.nicheIds ?? [],
    cityId: view.cityId ?? "",
    country: view.country ?? "IQ",
    languageIds: view.languageIds ?? [],
    verified: view.verified ?? false,
    accounts: (view.accounts ?? []).map(toCardAccount),
    primary: view.primary ? toCardAccount(view.primary) : null,
    startingRate: rate ? { platform: rate.platform ?? "instagram", format: rate.format ?? "post", price: rate.price ?? 0 } : null,
    saved: view.saved ?? false,
    invitedCampaignIds: view.invitedCampaignIds ?? [],
    joinedAt: view.joinedAt ?? "",
  };
}

export function toCreatorProfileView(view: Schemas["CreatorProfileView"]): CreatorProfileView {
  return {
    profile: toCreatorProfile(view.profile ?? {}),
    accounts: (view.accounts ?? []).map(toSocialAccountView),
    rateCards: (view.rateCards ?? []).map(toRateCard),
    verified: view.verified ?? false,
    completeness: {
      percent: view.completeness?.percent ?? 0,
      missing: (view.completeness?.missing ?? []) as ProfileCompleteness["missing"],
      platformsWithoutRate: view.completeness?.platformsWithoutRate ?? [],
    },
    viewer: view.viewer
      ? {
          saved: view.viewer.saved ?? false,
          invitedCampaignIds: view.viewer.invitedCampaignIds ?? [],
          unavailableCampaignIds: view.viewer.unavailableCampaignIds ?? [],
        }
      : null,
  };
}

export function toCreatorProfileRequest(input: CreatorProfileInput): Schemas["CreatorProfileRequest"] {
  return {
    displayName: input.displayName,
    photoFileId: input.photo?.id,
    bio: input.bio,
    nicheIds: input.nicheIds,
    country: input.country,
    cityId: input.cityId || undefined,
    languageIds: input.languageIds,
  };
}

export function toRateCardRequest(input: RateCardInput): Schemas["CreatorRateCardRequest"] {
  return { platform: input.platform, format: input.format, price: input.price, quantity: input.quantity };
}
