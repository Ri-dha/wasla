"use client";

import { useEffect, useId, useMemo, useRef, useState, type InputHTMLAttributes, type ReactNode } from "react";
import { CheckIcon, WarningIcon } from "@/components/shared/icons";
import { InitialsAvatar } from "@/components/shared/InitialsAvatar";
import { Money } from "@/components/shared/Money";
import { useI18n, type I18nKey } from "@/i18n/I18nProvider";
import { getDataSource, type DataError, type DeliverableType, type FileRef, type Locale, type Platform, type ReferenceLists } from "@/lib/data";
import { useData } from "@/lib/data/hooks";
import { cn } from "@/lib/utils";

export const PLATFORMS: Platform[] = ["instagram", "tiktok", "youtube"];

/** The formats a creator can price on each platform. */
export const FORMATS: Record<Platform, DeliverableType[]> = {
  instagram: ["reel", "story", "post"],
  tiktok: ["video"],
  youtube: ["video"],
};

export const platformKey = (platform: Platform): I18nKey => `creatorCommon.platform_${platform}`;
export const formatKey = (format: DeliverableType): I18nKey => `creatorCommon.format_${format}`;

export function localeTag(locale: Locale): string {
  return locale === "ckb" ? "ckb-IQ" : `${locale}-IQ`;
}

function toDate(iso: string): Date {
  // A calendar day is read as noon in Baghdad, so it never slips to the day before.
  return new Date(iso.length === 10 ? `${iso}T12:00:00+03:00` : iso);
}

/** Numbers, percentages and dates in the page's language. Dates are shown in Baghdad time. */
export function useFormat() {
  const { locale } = useI18n();
  return useMemo(() => {
    const tag = localeTag(locale);
    // British English for dates: day before month, 24-hour clock, as the designs show them.
    const dateTag = locale === "en" ? "en-GB" : tag;
    const number = new Intl.NumberFormat(tag, { maximumFractionDigits: 0 });
    const percent = new Intl.NumberFormat(tag, { style: "percent", maximumFractionDigits: 1 });
    const day = new Intl.DateTimeFormat(dateTag, { day: "numeric", month: "short", timeZone: "Asia/Baghdad" });
    const longDay = new Intl.DateTimeFormat(dateTag, { day: "numeric", month: "long", year: "numeric", timeZone: "Asia/Baghdad" });
    const time = new Intl.DateTimeFormat(dateTag, { hour: "2-digit", minute: "2-digit", timeZone: "Asia/Baghdad" });
    return {
      number: (value: number) => number.format(value),
      /** `6.8` -> "6.8%". */
      percent: (value: number) => percent.format(value / 100),
      /** "14 Mar" */
      day: (iso: string) => day.format(toDate(iso)),
      /** "14 March 2027" */
      longDay: (iso: string) => longDay.format(toDate(iso)),
      /** "06:00" */
      time: (iso: string) => time.format(toDate(iso)),
    };
  }, [locale]);
}

/** Niches, cities, languages and countries with a label lookup in the page's language. */
export function useReference() {
  const { locale } = useI18n();
  const { data } = useData("reference", () => getDataSource().reference.lists(), []);
  return useMemo(
    () => ({
      lists: data,
      label: (list: keyof ReferenceLists, id: string): string => data?.[list].find((item) => item.id === id)?.label[locale] ?? id,
    }),
    [data, locale],
  );
}

/** A photo or logo when there is one, initials when there is not. */
export function Avatar({
  name,
  image,
  shape = "person",
  size = "md",
  className,
}: {
  name: string;
  image: FileRef | null;
  shape?: "person" | "brand";
  size?: "sm" | "md" | "lg";
  className?: string;
}) {
  if (!image) return <InitialsAvatar name={name} shape={shape} size={size} className={className} />;
  const sizes = { sm: "size-8", md: "size-11", lg: "size-22" } as const;
  return (
    // eslint-disable-next-line @next/next/no-img-element -- demo files and uploads are object or public URLs of unknown size
    <img
      src={image.url}
      alt=""
      className={cn("flex-none bg-base-200 object-cover", shape === "brand" ? "rounded-xl" : "rounded-full", sizes[size], className)}
    />
  );
}

/** "IQD 400,000 to 900,000", or one amount when only one end is set. */
export function BudgetRange({ min, max, className }: { min: number | null; max: number | null; className?: string }) {
  const { t } = useI18n();
  if (min === null && max === null) return <span className={className}>{t("creatorCommon.noBudget")}</span>;
  if (min === null || max === null || min === max) return <Money amount={(min ?? max)!} className={className} />;
  return (
    <span className={cn("tabular-nums", className)}>
      <Money amount={min} /> {t("creatorCommon.to")} <Money amount={max} />
    </span>
  );
}

/** A line of facts separated by middle dots; empty parts are left out. */
export function DotList({ items, className }: { items: ReactNode[]; className?: string }) {
  const shown = items.filter((item) => item !== null && item !== undefined && item !== false && item !== "");
  return (
    <span className={className}>
      {shown.map((item, i) => (
        <span key={i}>
          {i > 0 && <span aria-hidden="true"> · </span>}
          {item}
        </span>
      ))}
    </span>
  );
}

/** What happened after an action: green for done, red for refused. */
export function Notice({ tone = "success", children, className }: { tone?: "success" | "error" | "info" | "warning"; children: ReactNode; className?: string }) {
  const tones = { success: "alert-success", error: "alert-error", info: "alert-info", warning: "alert-warning text-base-content" } as const;
  return (
    <div role={tone === "error" ? "alert" : "status"} className={cn("alert alert-soft text-sm", tones[tone], className)}>
      {tone === "success" ? <CheckIcon className="flex-none" /> : <WarningIcon className="flex-none" />}
      <span>{children}</span>
    </div>
  );
}

/** A data-layer error as a translated alert. */
export function ErrorNotice({ error, className }: { error: DataError | null; className?: string }) {
  const { tError } = useI18n();
  if (!error) return null;
  return (
    <Notice tone="error" className={className}>
      {tError(error.code)}
    </Notice>
  );
}

/** Placeholder blocks while a page's data loads. */
export function LoadingBlocks({ rows = 3 }: { rows?: number }) {
  const { t } = useI18n();
  return (
    <div role="status" aria-label={t("common.loading")} className="flex flex-col gap-4">
      {Array.from({ length: rows }, (_, i) => (
        <div key={i} className="skeleton h-28 w-full" />
      ))}
    </div>
  );
}

/** Digits only, whatever numerals or separators were typed. */
export function parseAmount(text: string): number | null {
  const digits = text
    .replace(/[٠-٩]/g, (d) => String(d.charCodeAt(0) - 0x0660))
    .replace(/[۰-۹]/g, (d) => String(d.charCodeAt(0) - 0x06f0))
    .replace(/\D/g, "")
    .slice(0, 12);
  return digits ? Number(digits) : null;
}

/** Whole dinars with thousands separators as you type. */
export function AmountInput({
  value,
  onChange,
  className,
  ...props
}: Omit<InputHTMLAttributes<HTMLInputElement>, "value" | "onChange" | "type"> & { value: number | null; onChange: (value: number | null) => void }) {
  return (
    <input
      type="text"
      inputMode="numeric"
      dir="ltr"
      autoComplete="off"
      className={cn("input h-11 w-full tabular-nums aria-invalid:input-error", className)}
      value={value === null ? "" : value.toLocaleString("en-US")}
      onChange={(event) => onChange(parseAmount(event.target.value))}
      {...props}
    />
  );
}

/** A modal on the native `<dialog>`: focus stays inside, Escape and the backdrop close it. */
export function Dialog({
  open,
  onClose,
  title,
  children,
  actions,
}: {
  open: boolean;
  onClose: () => void;
  title: string;
  children?: ReactNode;
  /** Buttons at the end of the box. */
  actions?: ReactNode;
}) {
  const { t } = useI18n();
  const ref = useRef<HTMLDialogElement>(null);
  const titleId = useId();
  useEffect(() => {
    const dialog = ref.current;
    if (!dialog) return;
    if (open && !dialog.open) dialog.showModal();
    if (!open && dialog.open) dialog.close();
  }, [open]);
  return (
    <dialog ref={ref} className="modal" aria-labelledby={titleId} onClose={onClose}>
      {open && (
        <div className="modal-box flex flex-col gap-4">
          <h2 id={titleId} className="text-lg font-semibold">
            {title}
          </h2>
          {children}
          {actions && <div className="modal-action mt-0 flex-wrap">{actions}</div>}
        </div>
      )}
      <form method="dialog" className="modal-backdrop">
        <button aria-label={t("creatorCommon.close")}>{t("creatorCommon.close")}</button>
      </form>
    </dialog>
  );
}

/** For browsers and embedded views where the Clipboard API is missing or refused. */
function legacyCopy(text: string): boolean {
  const field = document.createElement("textarea");
  field.value = text;
  field.setAttribute("readonly", "");
  field.style.position = "fixed";
  field.style.opacity = "0";
  document.body.appendChild(field);
  field.select();
  let ok = false;
  try {
    ok = document.execCommand("copy");
  } catch {
    ok = false;
  }
  field.remove();
  return ok;
}

/** Copies text to the clipboard; `state` is "copied" or "failed" for two seconds afterwards. */
export function useCopy() {
  const [state, setState] = useState<"idle" | "copied" | "failed">("idle");
  const timer = useRef<ReturnType<typeof setTimeout> | null>(null);
  useEffect(() => () => {
    if (timer.current) clearTimeout(timer.current);
  }, []);
  const copy = async (text: string) => {
    let ok = false;
    try {
      await navigator.clipboard.writeText(text);
      ok = true;
    } catch {
      ok = legacyCopy(text);
    }
    setState(ok ? "copied" : "failed");
    if (timer.current) clearTimeout(timer.current);
    timer.current = setTimeout(() => setState("idle"), 2500);
  };
  return { state, copy };
}

/** "today", "in 2 days" or "3 days late", from a whole number of days until something. */
export function useDaysPhrase() {
  const { t } = useI18n();
  const format = useFormat();
  return (days: number): string => {
    if (days === 0) return t("creatorCommon.today");
    if (days === 1) return t("creatorCommon.tomorrow");
    if (days > 1) return t("creatorCommon.inDays", { count: format.number(days) });
    if (days === -1) return t("creatorCommon.oneDayLate");
    return t("creatorCommon.daysLate", { count: format.number(-days) });
  };
}
