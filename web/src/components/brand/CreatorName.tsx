"use client";

import Link from "next/link";
import { useI18n } from "@/i18n/I18nProvider";
import { routes } from "@/lib/routes";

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
