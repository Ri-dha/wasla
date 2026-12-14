import type { InputHTMLAttributes } from "react";
import { cn } from "@/lib/utils";

/** daisyUI `input`, full width and 44px tall; turns red when `aria-invalid` is set. */
export function Input({ className, ...props }: InputHTMLAttributes<HTMLInputElement>) {
  return <input className={cn("input h-11 w-full aria-invalid:input-error", className)} {...props} />;
}
