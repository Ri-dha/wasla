import type { Locale, Translations } from "./types";

/**
 * Text someone wrote (a campaign title, a bio, a pitch) in the reader's language when the owner
 * provided it, else as written: `textOf(campaign, "title", locale)`.
 */
export function textOf<F extends string, T extends Record<F, string> & { i18n?: Translations<F> | Translations<string> }>(
  entity: T,
  field: F,
  locale: Locale,
): string {
  const translated = (entity.i18n as Translations<string> | undefined)?.[locale]?.[field];
  return translated || entity[field];
}
