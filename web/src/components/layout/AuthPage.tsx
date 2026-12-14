import type { ReactNode } from "react";
import { PageContainer } from "@/components/layout/PageContainer";
import { cn } from "@/lib/utils";

const widths = {
  sm: "max-w-[480px]",
  md: "max-w-[560px]",
} as const;

/**
 * The frame of a signed-out page (sign up, log in, verify email, reset password): a narrow,
 * vertically centred column with the page title above its card.
 */
export function AuthPage({
  title,
  description,
  width = "sm",
  children,
}: {
  title: string;
  description?: string;
  width?: keyof typeof widths;
  children: ReactNode;
}) {
  return (
    <PageContainer className={cn("justify-center", widths[width])}>
      <header className="space-y-1.5 text-center">
        <h1 className="text-3xl leading-tight font-bold tracking-tight rtl:tracking-normal">{title}</h1>
        {description && <p className="text-base-content/70">{description}</p>}
      </header>
      {children}
    </PageContainer>
  );
}
