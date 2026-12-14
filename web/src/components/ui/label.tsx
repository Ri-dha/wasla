import type { LabelHTMLAttributes } from "react";
import { cn } from "@/lib/utils";

/** daisyUI `label` for a form field: full-strength text that may wrap. */
export function Label({ className, ...props }: LabelHTMLAttributes<HTMLLabelElement>) {
  return (
    <label className={cn("label text-sm font-medium whitespace-normal text-base-content", className)} {...props} />
  );
}
