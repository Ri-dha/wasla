import type { HTMLAttributes } from "react";
import { cn } from "@/lib/utils";

/**
 * The column every page sits in: centred, 1200px at most (760px when `narrow`), with the page's
 * sections stacked 24px apart.
 */
export function PageContainer({
  narrow = false,
  className,
  ...props
}: HTMLAttributes<HTMLDivElement> & { narrow?: boolean }) {
  return (
    <div
      className={cn(
        "mx-auto flex w-full flex-1 flex-col gap-6 px-4 pt-8 pb-16 sm:px-6",
        narrow ? "max-w-[760px]" : "max-w-[1200px]",
        className,
      )}
      {...props}
    />
  );
}
