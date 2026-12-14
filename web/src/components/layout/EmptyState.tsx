import type { ReactNode } from "react";
import { cn } from "@/lib/utils";

/** What a list shows when it has nothing in it: a short title, why, and the next step. */
export function EmptyState({
  title,
  description,
  icon,
  action,
  className,
}: {
  title: string;
  description?: ReactNode;
  icon?: ReactNode;
  action?: ReactNode;
  className?: string;
}) {
  return (
    <div
      className={cn(
        "flex flex-col items-center gap-3 rounded-box border border-dashed border-base-300 bg-base-100 px-6 py-12 text-center",
        className,
      )}
    >
      {icon && (
        <span aria-hidden="true" className="flex size-12 items-center justify-center rounded-full bg-base-200 text-base-content/70">
          {icon}
        </span>
      )}
      <h2 className="text-lg font-semibold">{title}</h2>
      {description && <p className="max-w-md text-base-content/70">{description}</p>}
      {action && <div className="mt-2">{action}</div>}
    </div>
  );
}
