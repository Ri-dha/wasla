import type { ReactNode } from "react";
import { cn } from "@/lib/utils";

export interface Stat {
  label: string;
  value: ReactNode;
  hint?: ReactNode;
  /** Colours the hint: "error" for something overdue, "success" for good news. */
  tone?: "default" | "error" | "success" | "warning";
}

const hintTone = {
  default: "",
  error: "text-error",
  success: "text-success",
  warning: "text-accent",
} as const;

/** daisyUI `stats`: one row of figures on wide screens, a column on phones. */
export function StatRow({ stats, className }: { stats: Stat[]; className?: string }) {
  return (
    <dl
      className={cn(
        "stats stats-vertical w-full overflow-x-auto border border-base-300 bg-base-100 sm:stats-horizontal",
        className,
      )}
    >
      {stats.map((stat, i) => (
        <div key={i} className="stat">
          <dt className="stat-title">{stat.label}</dt>
          <dd className="stat-value text-2xl whitespace-nowrap tabular-nums sm:text-3xl">{stat.value}</dd>
          {stat.hint && <dd className={cn("stat-desc", hintTone[stat.tone ?? "default"])}>{stat.hint}</dd>}
        </div>
      ))}
    </dl>
  );
}
