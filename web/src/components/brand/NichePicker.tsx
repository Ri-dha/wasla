"use client";

import { useId } from "react";
import { useI18n } from "@/i18n/I18nProvider";
import type { ReferenceItem } from "@/lib/data";
import { CloseIcon } from "./icons";

const MAX_NICHES = 3;

/** Up to three niches: the chosen ones as removable tags, and a list to add another. */
export function NichePicker({
  niches,
  value,
  invalid,
  disabled,
  onChange,
}: {
  niches: ReferenceItem[];
  value: string[];
  invalid?: boolean;
  disabled?: boolean;
  onChange: (next: string[]) => void;
}) {
  const { t, locale } = useI18n();
  const id = useId();
  const labelOf = (nicheId: string) => niches.find((n) => n.id === nicheId)?.label[locale] ?? nicheId;
  const full = value.length >= MAX_NICHES;
  const rest = niches.filter((n) => !value.includes(n.id));

  return (
    <div className="flex flex-col gap-1.5">
      <label htmlFor={id} className="label text-sm font-medium whitespace-normal text-base-content">
        {t("brandEditor.niches")}
      </label>
      <div
        className={`flex min-h-11 flex-wrap items-center gap-2 rounded-field border bg-base-100 px-2 py-1.5 ${invalid ? "border-error" : "border-base-content/20"}`}
      >
        {value.map((nicheId) => (
          <span key={nicheId} className="badge h-9 gap-1 badge-neutral pe-1">
            {labelOf(nicheId)}
            <button
              type="button"
              className="btn btn-circle size-7 min-h-0 border-0 text-neutral-content btn-ghost btn-xs hover:bg-neutral-content/20"
              aria-label={t("brandEditor.nicheRemove", { niche: labelOf(nicheId) })}
              disabled={disabled}
              onClick={() => onChange(value.filter((v) => v !== nicheId))}
            >
              <CloseIcon width={14} height={14} />
            </button>
          </span>
        ))}
        <select
          id={id}
          className="select h-9 min-h-9 w-auto min-w-36 flex-1 select-ghost"
          value=""
          disabled={disabled || full || rest.length === 0}
          aria-describedby={`${id}-hint`}
          onChange={(event) => event.target.value && onChange([...value, event.target.value])}
        >
          <option value="">{full ? t("brandEditor.nicheFull") : t("brandEditor.nicheAdd")}</option>
          {rest.map((niche) => (
            <option key={niche.id} value={niche.id}>
              {niche.label[locale]}
            </option>
          ))}
        </select>
      </div>
      <p id={`${id}-hint`} className="sr-only">
        {t("brandEditor.nicheHint")}
      </p>
    </div>
  );
}
