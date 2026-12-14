"use client";

import Link from "next/link";
import type { ReactNode } from "react";
import { useI18n } from "@/i18n/I18nProvider";
import { cn } from "@/lib/utils";

export interface Breadcrumb {
  label: string;
  /** Leave out for the current page (the last crumb). */
  href?: string;
}

/** A page's title block: optional breadcrumbs, the h1, a muted description, and actions at the end. */
export function PageHeader({
  title,
  description,
  actions,
  breadcrumbs,
  className,
}: {
  title: ReactNode;
  description?: ReactNode;
  actions?: ReactNode;
  breadcrumbs?: Breadcrumb[];
  className?: string;
}) {
  const { t } = useI18n();
  return (
    <header className={cn("flex flex-col gap-2", className)}>
      {breadcrumbs && breadcrumbs.length > 0 && (
        <nav aria-label={t("common.breadcrumb")} className="breadcrumbs py-0 text-sm">
          <ul>
            {breadcrumbs.map((crumb, i) => (
              <li key={i}>
                {crumb.href ? (
                  <Link href={crumb.href} className="inline-flex min-h-11 items-center text-primary">
                    {crumb.label}
                  </Link>
                ) : (
                  <span aria-current="page" className="text-base-content/70">
                    {crumb.label}
                  </span>
                )}
              </li>
            ))}
          </ul>
        </nav>
      )}
      <div className="flex flex-wrap items-end justify-between gap-4">
        <div className="min-w-0 space-y-1">
          <h1 className="text-3xl leading-tight font-bold tracking-tight">{title}</h1>
          {description && <p className="text-base-content/70">{description}</p>}
        </div>
        {actions && <div className="flex flex-wrap items-center gap-3">{actions}</div>}
      </div>
    </header>
  );
}
