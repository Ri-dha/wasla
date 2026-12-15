import type { ReactNode } from "react";
import { cn } from "@/lib/utils";

const tones = {
  primary: "progress-primary",
  info: "progress-info",
  success: "progress-success",
  warning: "progress-warning",
  error: "progress-error",
  neutral: "",
} as const;

export interface ProgressRow {
  label: string;
  value: number;
  /** The value as shown at the end of the row: "168,000". */
  valueLabel: string;
  /** Wraps the label, for example in a link. */
  render?: (label: string) => ReactNode;
  /** Only when the rows are states that each own a colour; one series keeps the default. */
  tone?: keyof typeof tones;
}

/**
 * Labelled rows, each with its value and a bar scaled to the largest value (or to `max`). Every
 * number is printed, so the bars add nothing a reader cannot get from the text. With no rows, or
 * all values zero, it shows `empty` rather than a column of empty tracks.
 */
export function ProgressRows({
  rows,
  ariaLabel,
  max,
  empty = null,
  className,
}: {
  rows: ProgressRow[];
  ariaLabel: string;
  max?: number;
  empty?: ReactNode;
  className?: string;
}) {
  const top = max ?? Math.max(0, ...rows.map((row) => row.value));
  if (rows.length === 0 || top <= 0) return <>{empty}</>;
  return (
    <ul aria-label={ariaLabel} className={cn("flex flex-col gap-3", className)}>
      {rows.map((row, i) => (
        <li key={i}>
          <div className="flex items-baseline justify-between gap-3 text-sm">
            <span className="min-w-0">{row.render ? row.render(row.label) : row.label}</span>
            <span className="whitespace-nowrap tabular-nums">{row.valueLabel}</span>
          </div>
          <progress aria-hidden="true" className={cn("progress", tones[row.tone ?? "primary"])} value={row.value} max={top} />
        </li>
      ))}
    </ul>
  );
}
