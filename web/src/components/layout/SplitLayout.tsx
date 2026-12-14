import type { ReactNode } from "react";
import { cn } from "@/lib/utils";

/**
 * A wide body next to a narrower side column. The two wrap, so on a phone they stack: body first,
 * unless `sideFirst` puts the side column (filters, for example) on top.
 */
export function SplitLayout({
  side,
  children,
  sideFirst = false,
  wideSide = false,
  className,
}: {
  side: ReactNode;
  children: ReactNode;
  sideFirst?: boolean;
  /** A 360px side column instead of 280px. */
  wideSide?: boolean;
  className?: string;
}) {
  return (
    <div className={cn("flex flex-wrap items-start gap-6", className)}>
      <div className={cn("flex min-w-0 grow-[999] basis-[560px] flex-col gap-4", sideFirst && "order-2")}>
        {children}
      </div>
      <aside
        className={cn(
          "flex max-w-full min-w-0 grow flex-col gap-4",
          wideSide ? "basis-[360px]" : "basis-[280px]",
          sideFirst && "order-1",
        )}
      >
        {side}
      </aside>
    </div>
  );
}
