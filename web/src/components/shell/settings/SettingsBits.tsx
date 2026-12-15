import type { ReactNode } from "react";
import { Card } from "@/components/ui/card";
import { cn } from "@/lib/utils";

/** One card of the settings page, with its heading. */
export function SettingsSection({
  id,
  title,
  intro,
  danger = false,
  children,
}: {
  id: string;
  title: string;
  intro?: ReactNode;
  danger?: boolean;
  children: ReactNode;
}) {
  return (
    <Card id={id} role="region" aria-labelledby={`${id}-title`} className={cn("scroll-mt-4 gap-4 sm:p-7", danger && "border-error/30")}>
      <div className="space-y-1">
        <h2 id={`${id}-title`} className={cn("text-xl font-semibold", danger && "text-error")}>
          {title}
        </h2>
        {intro && <p className="text-sm text-base-content/70">{intro}</p>}
      </div>
      {children}
    </Card>
  );
}

/** A setting with its current value on one side and what you can do about it on the other. */
export function SettingRow({ label, value, action }: { label: string; value: ReactNode; action?: ReactNode }) {
  return (
    <div className="flex flex-wrap items-center justify-between gap-x-4 gap-y-2">
      <div className="min-w-0">
        <div className="font-medium">{label}</div>
        <div className="text-sm text-base-content/70">{value}</div>
      </div>
      {action && <div className="flex flex-none flex-wrap items-center gap-2">{action}</div>}
    </div>
  );
}

/** A success notice after a change. */
export function SavedNote({ children }: { children: ReactNode }) {
  return (
    <div role="status" className="alert alert-success alert-soft text-sm">
      <span>{children}</span>
    </div>
  );
}
