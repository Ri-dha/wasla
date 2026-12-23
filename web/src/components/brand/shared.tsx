"use client";

import { useEffect, useMemo, useRef, type ReactNode } from "react";
import { InitialsAvatar } from "@/components/shared/InitialsAvatar";
import { WarningIcon } from "@/components/shared/icons";
import { Button } from "@/components/ui/button";
import { useI18n, type I18nKey } from "@/i18n/I18nProvider";
import {
  DEMO_TODAY,
  getDataSource,
  isDemoMode,
  type DataError,
  type DeliverableType,
  type FileRef,
  type Platform,
  type ReferenceItem,
  type ReferenceLists,
} from "@/lib/data";
import { useData } from "@/lib/data/hooks";
import { baghdadToday, formatDate, formatIqd, formatIqdRange, formatList, formatNumber, formatPercent } from "@/lib/format";
import { cn } from "@/lib/utils";

/** Today's calendar day (`YYYY-MM-DD`) in Baghdad: the fixed demo day in demo mode. */
export function today(): string {
  return isDemoMode ? DEMO_TODAY : baghdadToday();
}

const DAY_MS = 86_400_000;
const dayNumber = (day: string) => {
  const [y, m, d] = day.slice(0, 10).split("-").map(Number);
  return Math.floor(Date.UTC(y, m - 1, d) / DAY_MS);
};
/** Whole days from `from` to `to` (calendar days). */
export const daysBetween = (from: string, to: string) => dayNumber(to) - dayNumber(from);

export const PLATFORMS: Platform[] = ["instagram", "tiktok", "youtube"];
export const DELIVERABLE_TYPES: DeliverableType[] = ["post", "reel", "story", "video"];

export const platformKey: Record<Platform, I18nKey> = {
  instagram: "brandCommon.platform_instagram",
  tiktok: "brandCommon.platform_tiktok",
  youtube: "brandCommon.platform_youtube",
};
export const typeKey: Record<DeliverableType, I18nKey> = {
  post: "brandCommon.type_post",
  reel: "brandCommon.type_reel",
  story: "brandCommon.type_story",
  video: "brandCommon.type_video",
};

/** Formatters in the page's language. */
export function useFormat() {
  const { locale, t } = useI18n();
  return useMemo(
    () => ({
      number: (value: number) => formatNumber(value, locale),
      /** `rate` is already a percentage, e.g. 6.8. */
      percent: (rate: number) => formatPercent(rate, locale, 1),
      money: (amount: number) => formatIqd(amount, locale),
      compactMoney: (amount: number) => formatIqd(amount, locale, { compact: true }),
      /** "IQD 500,000 – 1,500,000" */
      moneyRange: (min: number, max: number) => formatIqdRange(min, max, locale),
      /** "price and due date" */
      and: (parts: string[]) => formatList(parts, locale, "and"),
      /** "Instagram, TikTok" */
      commas: (parts: string[]) => formatList(parts, locale, "commas"),
      /** "20 Mar" */
      day: (day: string) => formatDate(day.slice(0, 10), locale, "day"),
      /** "20 Mar 2027" */
      fullDay: (day: string) => formatDate(day.slice(0, 10), locale, "dayYear"),
      /** "Today", "Yesterday", "9 days ago" */
      ago: (days: number) =>
        days <= 0 ? t("brandCommon.today") : days === 1 ? t("brandCommon.yesterday") : t("brandCommon.daysAgo", { days: formatNumber(days, locale) }),
    }),
    [locale, t],
  );
}

/** Niches, cities, languages, industries and countries, with a label lookup in the page's language. */
export function useReference() {
  const { locale } = useI18n();
  const state = useData<ReferenceLists>("brand:reference", () => getDataSource().reference.lists());
  const lists = state.data;
  return useMemo(() => {
    const labelIn = (items: ReferenceItem[] | undefined, id: string) => items?.find((item) => item.id === id)?.label[locale] ?? id;
    return {
      lists,
      loading: state.loading,
      error: state.error,
      label: (item: ReferenceItem) => item.label[locale],
      niche: (id: string) => labelIn(lists?.niches, id),
      city: (id: string) => labelIn(lists?.cities, id),
      language: (id: string) => labelIn(lists?.languages, id),
      industry: (id: string) => labelIn(lists?.industries, id),
      country: (id: string) => labelIn(lists?.countries, id),
    };
  }, [lists, locale, state.loading, state.error]);
}

/** A failed load or action, translated, with an optional retry. */
export function ErrorAlert({ error, onRetry, className }: { error: DataError | null; onRetry?: () => void; className?: string }) {
  const { t, tError } = useI18n();
  if (!error) return null;
  return (
    <div role="alert" className={cn("alert alert-error alert-soft text-sm", className)}>
      <WarningIcon className="flex-none" />
      <span>{tError(error.code)}</span>
      {onRetry && (
        <Button variant="outline" size="sm" onClick={onRetry}>
          {t("brandCommon.retry")}
        </Button>
      )}
    </div>
  );
}

/** Good news after an action. */
export function SuccessAlert({ children, className }: { children: ReactNode; className?: string }) {
  if (!children) return null;
  return (
    <div role="status" className={cn("alert alert-success alert-soft text-sm", className)}>
      {children}
    </div>
  );
}

/** Placeholder blocks while a page's first load runs. */
export function LoadingBlocks({ rows = 3, className }: { rows?: number; className?: string }) {
  const { t } = useI18n();
  return (
    <div role="status" aria-label={t("common.loading")} className={cn("flex flex-col gap-4", className)}>
      {Array.from({ length: rows }, (_, i) => (
        <div key={i} className="skeleton h-24 w-full" />
      ))}
    </div>
  );
}

const avatarSizes = { sm: "size-8", md: "size-11", lg: "size-22" } as const;

/** A photo or logo when there is one, else initials. Decorative: the name is always next to it. */
export function Avatar({
  name,
  image,
  shape = "person",
  size = "md",
}: {
  name: string;
  image: FileRef | null | undefined;
  shape?: "person" | "brand";
  size?: keyof typeof avatarSizes;
}) {
  if (!image) return <InitialsAvatar name={name} shape={shape} size={size} />;
  return (
    // eslint-disable-next-line @next/next/no-img-element
    <img
      src={image.url}
      alt=""
      className={cn("flex-none border border-base-300 bg-base-200 object-cover", shape === "brand" ? "rounded-xl" : "rounded-full", avatarSizes[size])}
    />
  );
}

/** A daisyUI modal that asks before something that cannot be undone. */
export function ConfirmDialog({
  open,
  title,
  body,
  confirmLabel,
  danger = false,
  pending = false,
  error,
  onConfirm,
  onClose,
}: {
  open: boolean;
  title: string;
  body?: ReactNode;
  confirmLabel: string;
  danger?: boolean;
  pending?: boolean;
  error?: DataError | null;
  onConfirm: () => void;
  onClose: () => void;
}) {
  const { t } = useI18n();
  const ref = useModal(open);
  return (
    <dialog ref={ref} className="modal" onClose={onClose}>
      <div className="modal-box">
        <h2 className="text-lg font-semibold">{title}</h2>
        {body && <div className="pt-3 text-base-content/70">{body}</div>}
        <ErrorAlert error={error ?? null} className="mt-4" />
        <div className="modal-action">
          <Button variant="ghost" onClick={onClose} disabled={pending}>
            {t("brandCommon.cancel")}
          </Button>
          <Button variant={danger ? "danger" : "default"} onClick={onConfirm} disabled={pending}>
            {pending && <span className="loading loading-spinner loading-sm" aria-hidden="true" />}
            {confirmLabel}
          </Button>
        </div>
      </div>
      <form method="dialog" className="modal-backdrop">
        <button type="submit">{t("brandCommon.close")}</button>
      </form>
    </dialog>
  );
}

/** Opens and closes a `<dialog>` as `open` changes. */
export function useModal(open: boolean) {
  const ref = useRef<HTMLDialogElement>(null);
  useEffect(() => {
    const dialog = ref.current;
    if (!dialog) return;
    if (open && !dialog.open) dialog.showModal();
    if (!open && dialog.open) dialog.close();
  }, [open]);
  return ref;
}

/** Digits only, from text typed with Latin or Arabic-Indic numerals. */
export function digitsOf(text: string): string {
  return text
    .replace(/[٠-٩]/g, (d) => String(d.charCodeAt(0) - 0x0660))
    .replace(/[۰-۹]/g, (d) => String(d.charCodeAt(0) - 0x06f0))
    .replace(/\D/g, "")
    .replace(/^0+(?=\d)/, "")
    .slice(0, 12);
}

/** "1500000" -> "1,500,000", for amount inputs (always Latin digits, left-to-right). */
export function groupDigits(digits: string): string {
  return digits === "" ? "" : Number(digits).toLocaleString("en-US");
}

/** The number typed in an amount input, or null when it is empty. */
export function amountOf(text: string): number | null {
  const digits = digitsOf(text);
  return digits === "" ? null : Number(digits);
}
