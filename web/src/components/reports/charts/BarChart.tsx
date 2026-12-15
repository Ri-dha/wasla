import type { ReactNode } from "react";
import { cn } from "@/lib/utils";
import { shownLabels } from "./labels";

export interface Bar {
  /** Under the bar: a month, "Day 1". */
  label: string;
  value: number;
  /** The full reading, shown on hover and focus: "March: IQD 1,600,000". */
  title: string;
  /** Short form printed above the bar when it is the notable one: "1.6M". */
  valueLabel: string;
}

/**
 * Vertical bars for one series, in the theme's primary colour. Only the highest bar carries its
 * value; every bar gives its full reading on hover and keyboard focus. The row follows the page
 * direction, so in Arabic and Kurdish time runs right to left and the newest bar sits at the end.
 * When there is nothing to draw (no bars, or every value is zero) it shows `empty` instead of a
 * row of flat bars.
 */
export function BarChart({
  bars,
  ariaLabel,
  empty = null,
  className,
}: {
  bars: Bar[];
  /** Describes the data for screen readers: "Spend by month: October IQD 600,000, ...". */
  ariaLabel: string;
  empty?: ReactNode;
  className?: string;
}) {
  const max = Math.max(0, ...bars.map((bar) => bar.value));
  if (max <= 0) return <>{empty}</>;
  const notable = bars.findIndex((bar) => bar.value === max);
  const shown = shownLabels(bars.map((bar) => bar.label));

  return (
    <div className={cn("flex flex-col gap-1.5", className)}>
      <ul role="list" aria-label={ariaLabel} className="flex h-44 items-stretch gap-1 border-b border-base-content/30 sm:gap-2">
        {bars.map((bar, i) => (
          <li key={i} className="flex min-w-0 flex-1 flex-col items-center justify-end gap-1">
            {i === notable && (
              <span aria-hidden="true" className="text-xs font-semibold whitespace-nowrap tabular-nums">
                {bar.valueLabel}
              </span>
            )}
            <span
              className={cn("tooltip w-full max-w-10", i < bars.length / 2 ? "tooltip-right rtl:tooltip-left" : "tooltip-left rtl:tooltip-right")}
              data-tip={bar.title}
              style={{ height: `${bar.value > 0 ? Math.max((bar.value / max) * 86, 1.5) : 0}%` }}
            >
              <span
                tabIndex={0}
                role="img"
                aria-label={bar.title}
                className="block size-full rounded-t bg-primary outline-offset-2 hover:opacity-80 focus-visible:outline-2 focus-visible:outline-base-content"
              />
            </span>
          </li>
        ))}
      </ul>
      <div aria-hidden="true" className="flex gap-1 text-xs text-base-content/70 sm:gap-2">
        {bars.map((bar, i) => (
          <span key={i} className="flex min-w-0 flex-1 justify-center whitespace-nowrap">
            {shown[i] ? bar.label : ""}
          </span>
        ))}
      </div>
    </div>
  );
}
