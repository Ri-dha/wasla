import type { components } from "@/lib/api/schema";
import type { AudienceSlice, CreatorCard, FollowerPoint, SocialAccountView, StatsSnapshot } from "../types";

type Schemas = components["schemas"];

const toSlices = (slices: Schemas["AudienceSliceView"][] | null | undefined): AudienceSlice[] | null =>
  slices ? slices.map((slice) => ({ label: slice.label ?? "", percent: slice.percent ?? 0 })) : null;

function toSnapshot(view: Schemas["StatsSnapshotView"]): StatsSnapshot {
  return {
    id: view.id ?? "",
    accountId: view.accountId ?? "",
    followers: view.followers ?? 0,
    avgViews: view.avgViews ?? 0,
    avgLikes: view.avgLikes ?? 0,
    avgComments: view.avgComments ?? 0,
    engagementRate: view.engagementRate ?? 0,
    audienceByCountry: toSlices(view.audienceByCountry),
    audienceByAge: toSlices(view.audienceByAge),
    takenAt: view.takenAt ?? "",
  };
}

export const toFollowerPoint = (point: Schemas["FollowerPointView"]): FollowerPoint => ({ month: point.month ?? "", followers: point.followers ?? 0 });

export function toSocialAccountView(view: Schemas["SocialAccountView"]): SocialAccountView {
  return {
    id: view.id ?? "",
    creatorId: view.creatorId ?? "",
    platform: view.platform ?? "instagram",
    handle: view.handle ?? "",
    status: view.status === "disconnected" ? "disconnected" : "connected",
    connectedAt: view.connectedAt ?? "",
    lastSyncedAt: view.lastSyncedAt ?? null,
    latest: view.latest ? toSnapshot(view.latest) : null,
    history: (view.history ?? []).map(toFollowerPoint),
    ageDays: view.ageDays ?? null,
    stale: view.stale ?? false,
  };
}

export function toCardAccount(view: Schemas["CardAccountView"]): CreatorCard["accounts"][number] {
  return {
    platform: view.platform ?? "instagram",
    handle: view.handle ?? "",
    followers: view.followers ?? 0,
    engagementRate: view.engagementRate ?? 0,
    avgViews: view.avgViews ?? 0,
    lastSyncedAt: view.lastSyncedAt ?? null,
    ageDays: view.ageDays ?? null,
    stale: view.stale ?? false,
  };
}
