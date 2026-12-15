"use client";

import { useId, type InputHTMLAttributes, type ReactNode } from "react";
import { WarningIcon } from "@/components/shared/icons";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import type { ApiProblem } from "@/lib/api/client";

/** A labelled input that marks itself invalid when the API rejected this field. */
export function Field({
  name,
  label,
  hint,
  problem,
  invalid,
  labelAction,
  ...props
}: InputHTMLAttributes<HTMLInputElement> & {
  name: string;
  label: string;
  hint?: string;
  problem: ApiProblem | null;
  /** Marks the field invalid for a reason other than the API naming it. */
  invalid?: boolean;
  /** A link shown at the end of the label's row ("Forgot password?"). */
  labelAction?: ReactNode;
}) {
  const id = useId();
  return (
    <div className="space-y-2">
      {labelAction ? (
        <div className="flex flex-wrap items-center justify-between gap-x-3">
          <Label htmlFor={id}>{label}</Label>
          {labelAction}
        </div>
      ) : (
        <Label htmlFor={id}>{label}</Label>
      )}
      <Input
        id={id}
        name={name}
        aria-invalid={invalid || !!problem?.fields?.[name]}
        aria-describedby={hint ? `${id}-hint` : undefined}
        {...props}
      />
      {hint && (
        <p id={`${id}-hint`} className="text-sm text-base-content/70">
          {hint}
        </p>
      )}
    </div>
  );
}

export function FormError({ message }: { message: string | null }) {
  if (!message) return null;
  return (
    <div role="alert" className="alert alert-error alert-soft text-sm">
      <WarningIcon className="flex-none" />
      <span>{message}</span>
    </div>
  );
}
