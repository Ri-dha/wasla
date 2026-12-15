import type { HTMLAttributes } from "react";
import { cn } from "@/lib/utils";

/** daisyUI `card` on a white surface with a hairline border. Pass `padded={false}` for lists and tables. */
export function Card({
  className,
  padded = true,
  ...props
}: HTMLAttributes<HTMLDivElement> & { padded?: boolean }) {
  return <div className={cn("card border border-base-300 bg-base-100", padded && "p-5", className)} {...props} />;
}

export function CardTitle({ className, ...props }: HTMLAttributes<HTMLHeadingElement>) {
  return <h2 className={cn("card-title", className)} {...props} />;
}
