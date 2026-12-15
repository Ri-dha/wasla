"use client";

import { useI18n } from "@/i18n/I18nProvider";
import { formatIqd } from "@/lib/money";
import { cn } from "@/lib/utils";

/** An amount in whole Iraqi dinars, in the reader's locale, with figures that line up in columns. */
export function Money({ amount, className }: { amount: number; className?: string }) {
  const { locale } = useI18n();
  return <bdi className={cn("whitespace-nowrap tabular-nums", className)}>{formatIqd(amount, locale)}</bdi>;
}
