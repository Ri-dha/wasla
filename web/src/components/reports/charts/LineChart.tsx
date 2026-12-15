import type { ReactNode } from "react";
import { cn } from "@/lib/utils";
import { shownLabels } from "./labels";

export interface LinePoint {
  /** Under the plot: a month. */
  label: string;
  value: number;
  /** The full reading, shown on hover and focus: "March: 40,200". */
  title: string;
  /** The value as printed next to the first and last point. */
  valueLabel: string;
}

/**
 * One series over time: a 2px line in the theme's primary colour on a light horizontal grid, a
 * marker per point with its reading on hover and focus, and the first and last value printed.
 * In right-to-left pages the plot is mirrored, so the newest value sits at the end side.
 * With fewer than two points there is no trend to draw and it shows `empty`.
 */
export function LineChart({
  points,
  ariaLabel,
  empty = null,
  className,
}: {
  points: LinePoint[];
  /** Describes the data for screen readers: "Instagram followers rose from 35,100 in October to 40,200 in March". */
  ariaLabel: string;
  empty?: ReactNode;
  className?: string;
}) {
  if (points.length < 2) return <>{empty}</>;
  const values = points.map((point) => point.value);
  const min = Math.min(...values);
  const max = Math.max(...values);
  const x = (i: number) => (i / (points.length - 1)) * 100;
  // Top 12% and bottom 12% stay free so markers and labels are never clipped. A flat series sits in the middle.
  const y = (value: number) => (max === min ? 50 : 88 - ((value - min) / (max - min)) * 76);
  const path = points.map((point, i) => `${i === 0 ? "M" : "L"}${x(i).toFixed(2)} ${y(point.value).toFixed(2)}`).join(" ");
  const first = points[0];
  const last = points[points.length - 1];
  const shown = shownLabels(points.map((point) => point.label));

  return (
    <div className={cn("flex flex-col gap-1.5", className)}>
      <ul role="list" aria-label={ariaLabel} className="relative ms-2 me-16 h-44">
        <li aria-hidden="true" className="absolute inset-0">
          <svg viewBox="0 0 100 100" preserveAspectRatio="none" className="size-full overflow-visible rtl:-scale-x-100">
            <g stroke="var(--color-base-300)" strokeWidth="1">
              {[20, 50, 80].map((line) => (
                <path key={line} d={`M0 ${line}H100`} vectorEffect="non-scaling-stroke" />
              ))}
            </g>
            <path
              d={path}
              fill="none"
              stroke="var(--color-primary)"
              strokeWidth="2"
              strokeLinejoin="round"
              strokeLinecap="round"
              vectorEffect="non-scaling-stroke"
            />
          </svg>
        </li>
        {points.map((point, i) => (
          <li
            key={i}
            className={cn(
              "tooltip absolute size-6 -translate-y-1/2 -translate-x-1/2 rtl:translate-x-1/2",
              i < points.length / 2 ? "tooltip-right rtl:tooltip-left" : "tooltip-left rtl:tooltip-right",
            )}
            data-tip={point.title}
            style={{ insetInlineStart: `${x(i)}%`, top: `${y(point.value)}%` }}
          >
            <span
              tabIndex={0}
              role="img"
              aria-label={point.title}
              title={point.title}
              className="absolute inset-1.5 rounded-full bg-primary ring-2 ring-base-100 outline-offset-2 focus-visible:outline-2 focus-visible:outline-base-content"
            />
          </li>
        ))}
        <li
          aria-hidden="true"
          className="absolute ms-3 -translate-y-1/2 text-xs font-semibold whitespace-nowrap tabular-nums"
          style={{ insetInlineStart: "100%", top: `${y(last.value)}%` }}
        >
          {last.valueLabel}
        </li>
        <li
          aria-hidden="true"
          className="absolute mt-2.5 text-xs whitespace-nowrap text-base-content/70 tabular-nums"
          style={{ insetInlineStart: 0, top: `${y(first.value)}%` }}
        >
          {first.valueLabel}
        </li>
      </ul>
      <div aria-hidden="true" className="ms-2 me-16 flex justify-between text-xs text-base-content/70">
        {points.map((point, i) => (
          <span key={i} className="w-0 whitespace-nowrap">
            {/* The first label starts under its point and the last one ends under its point, so neither leaves the card. */}
            <span
              className={cn(
                "inline-block",
                i === points.length - 1 ? "-translate-x-full rtl:translate-x-full" : i > 0 && "-translate-x-1/2 rtl:translate-x-1/2",
              )}
            >
              {shown[i] ? point.label : ""}
            </span>
          </span>
        ))}
      </div>
    </div>
  );
}
