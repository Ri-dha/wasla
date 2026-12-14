import { cn } from "@/lib/utils";

const sizes = {
  sm: "size-8 text-xs",
  md: "size-11 text-base",
  lg: "size-22 text-3xl",
} as const;

/** Up to two initials: the first letters of the first two words. */
export function initialsOf(name: string): string {
  const letters = name
    .trim()
    .split(/\s+/)
    .filter(Boolean)
    .slice(0, 2)
    .map((word) => Array.from(word)[0]?.toLocaleUpperCase() ?? "");
  // A zero-width non-joiner keeps two Arabic-script initials from joining into one word.
  return letters.join("‌");
}

/**
 * Stands in for a photo or logo: a circle for a person, a rounded square for a brand. It is
 * decorative (the name is always shown or labelled next to it), so it is hidden from screen readers.
 */
export function InitialsAvatar({
  name,
  shape = "person",
  size = "md",
  className,
}: {
  name: string;
  shape?: "person" | "brand";
  size?: keyof typeof sizes;
  className?: string;
}) {
  return (
    <span
      aria-hidden="true"
      className={cn(
        "inline-flex flex-none items-center justify-center font-bold select-none",
        shape === "brand" ? "rounded-xl bg-secondary/10 text-secondary" : "rounded-full bg-primary/10 text-primary",
        sizes[size],
        className,
      )}
    >
      {initialsOf(name)}
    </span>
  );
}
