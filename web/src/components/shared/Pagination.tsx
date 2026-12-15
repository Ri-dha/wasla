"use client";

import Link from "next/link";
import { useI18n } from "@/i18n/I18nProvider";
import { cn } from "@/lib/utils";

/** Page numbers to show: the first, the last and the ones around the current page; 0 marks a gap. */
function pagesToShow(page: number, pageCount: number): number[] {
  const wanted = new Set([1, pageCount, page - 1, page, page + 1]);
  const pages = [...wanted].filter((p) => p >= 1 && p <= pageCount).sort((a, b) => a - b);
  return pages.flatMap((p, i) => (i > 0 && p - pages[i - 1] > 1 ? [0, p] : [p]));
}

/**
 * daisyUI `join` of page buttons. Pages count from 1. Give `hrefFor` when the page lives in the
 * URL (links), or `onPageChange` when it lives in state (buttons).
 */
export function Pagination({
  page,
  pageCount,
  hrefFor,
  onPageChange,
  className,
}: {
  page: number;
  pageCount: number;
  hrefFor?: (page: number) => string;
  onPageChange?: (page: number) => void;
  className?: string;
}) {
  const { t } = useI18n();
  if (pageCount <= 1) return null;

  const item = "join-item btn min-h-11 min-w-11";
  const control = (
    target: number,
    label: string,
    options: { key?: number; current?: boolean; ariaLabel?: string } = {},
  ) => {
    const disabled = target < 1 || target > pageCount;
    const className = cn(item, options.current && "btn-active", disabled && "btn-disabled");
    if (hrefFor && !disabled) {
      return (
        <Link
          key={options.key}
          href={hrefFor(target)}
          className={className}
          aria-current={options.current ? "page" : undefined}
          aria-label={options.ariaLabel}
        >
          {label}
        </Link>
      );
    }
    return (
      <button
        key={options.key}
        type="button"
        className={className}
        disabled={disabled}
        aria-current={options.current ? "page" : undefined}
        aria-label={options.ariaLabel}
        onClick={() => onPageChange?.(target)}
      >
        {label}
      </button>
    );
  };

  return (
    <nav aria-label={t("common.pagination")} className={cn("join", className)}>
      {control(page - 1, t("common.previous"))}
      {pagesToShow(page, pageCount).map((p, i) =>
        p === 0 ? (
          <span key={`gap-${i}`} aria-hidden="true" className={cn(item, "btn-disabled")}>
            …
          </span>
        ) : (
          control(p, String(p), { key: p, current: p === page, ariaLabel: t("common.pageNumber", { page: p }) })
        ),
      )}
      {control(page + 1, t("common.next"))}
    </nav>
  );
}
