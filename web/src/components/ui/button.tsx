import type { ButtonHTMLAttributes } from "react";
import { cn } from "@/lib/utils";

// daisyUI `btn`. The default size is raised to 44px so it is a comfortable touch target.
const variants = {
  default: "btn-primary",
  secondary: "btn-secondary",
  outline: "btn-outline",
  ghost: "btn-ghost",
  link: "btn-link",
  danger: "btn-error",
} as const;

const sizes = {
  default: "min-h-11",
  sm: "btn-sm min-h-9",
  lg: "btn-lg",
} as const;

export interface ButtonVariantProps {
  variant?: keyof typeof variants | null;
  size?: keyof typeof sizes | null;
  /** Full width. */
  block?: boolean;
  className?: string;
}

/** Class names for a button; use it on a `<Link>` that should look like one. */
export function buttonVariants({ variant, size, block, className }: ButtonVariantProps = {}): string {
  return cn("btn", variants[variant ?? "default"], sizes[size ?? "default"], block && "btn-block", className);
}

export function Button({
  className,
  variant,
  size,
  block,
  type = "button",
  ...props
}: ButtonHTMLAttributes<HTMLButtonElement> & ButtonVariantProps) {
  return <button type={type} className={buttonVariants({ variant, size, block, className })} {...props} />;
}
