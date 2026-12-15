"use client";

import Link from "next/link";
import { useI18n } from "@/i18n/I18nProvider";
import { getDataSource } from "@/lib/data";
import { useData } from "@/lib/data/hooks";
import { routes } from "@/lib/routes";

/**
 * Public handles for the creators on screen, by creator id; null when a creator's public page is
 * switched off. Search results and applicant rows do not carry the handle, so it is read from
 * each creator's profile.
 */
export function useCreatorHandles(creatorIds: string[]): Record<string, string | null> {
  const key = [...new Set(creatorIds)].sort().join(",");
  const { data } = useData(
    key ? `brand:handles:${key}` : null,
    async () => {
      const ds = getDataSource();
      const pairs = await Promise.all(
        key.split(",").map(async (id): Promise<[string, string | null]> => {
          try {
            const view = await ds.profiles.getCreator(id);
            return [id, view.profile.publicProfileEnabled ? view.profile.publicHandle : null];
          } catch {
            return [id, null];
          }
        }),
      );
      return Object.fromEntries(pairs);
    },
    [key],
  );
  return data ?? {};
}

/** A creator's name, linking to their public profile when they have one. */
export function CreatorName({ name, handle }: { name: string; handle: string | null | undefined }) {
  const { locale } = useI18n();
  if (!handle) return <span className="font-semibold">{name}</span>;
  return (
    <Link href={routes.creator(locale, handle)} className="link font-semibold link-hover">
      {name}
    </Link>
  );
}
