import type { ReactNode } from "react";
import { Card } from "@/components/ui/card";
import { cn } from "@/lib/utils";

const tones = {
  primary: "bg-primary/10 text-primary",
  success: "bg-success/10 text-success",
  error: "bg-error/10 text-error",
} as const;

/** One outcome of a flow (sent, done, failed): an icon, what happened, and the next step. */
export function StateCard({
  icon,
  tone = "primary",
  title,
  children,
  action,
  className,
}: {
  icon: ReactNode;
  tone?: keyof typeof tones;
  title: string;
  /** The explanation, as one or more paragraphs or an alert. */
  children?: ReactNode;
  /** A button or link: what to do next. */
  action?: ReactNode;
  className?: string;
}) {
  return (
    <Card className={cn("items-start gap-3.5", className)}>
      <span aria-hidden="true" className={cn("flex size-11 items-center justify-center rounded-full", tones[tone])}>
        {icon}
      </span>
      <h2 className="text-xl leading-snug font-semibold">{title}</h2>
      {children}
      {action}
    </Card>
  );
}
