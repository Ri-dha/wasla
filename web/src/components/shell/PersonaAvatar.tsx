import { InitialsAvatar } from "@/components/shared/InitialsAvatar";
import type { I18nKey } from "@/i18n/I18nProvider";
import type { DemoPersona, PersonaKind } from "@/lib/data";
import { cn } from "@/lib/utils";

/** One line on what each ready-made account is for. */
export const personaHint: Record<PersonaKind, I18nKey> = {
  brand: "shellDemo.personaBrand",
  creator: "shellDemo.personaCreator",
  admin: "shellDemo.personaAdmin",
  creator_in_review: "shellDemo.personaInReview",
  creator_unverified: "shellDemo.personaUnverified",
};

export const roleLabel: Record<DemoPersona["role"], I18nKey> = {
  BRAND: "shellCommon.roleBrand",
  CREATOR: "shellCommon.roleCreator",
  ADMIN: "shellCommon.roleAdmin",
};

/** The persona's logo or photo, or its initials. Decorative: the name is always next to it. */
export function PersonaAvatar({ persona, size = "md" }: { persona: DemoPersona; size?: "sm" | "md" }) {
  const shape = persona.role === "BRAND" ? "brand" : "person";
  if (!persona.image) return <InitialsAvatar name={persona.displayName} shape={shape} size={size} />;
  return (
    // eslint-disable-next-line @next/next/no-img-element -- a small demo file from /public
    <img
      src={persona.image.url}
      alt=""
      className={cn(
        "flex-none bg-base-200 object-cover",
        size === "sm" ? "size-8" : "size-11",
        shape === "brand" ? "rounded-xl" : "rounded-full",
      )}
    />
  );
}
