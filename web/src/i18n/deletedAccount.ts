import type { Locale } from "./config";

/**
 * What stands in for the name of someone whose account was deleted. The data layer puts it on the
 * entity as a translated name, so every page that shows a name shows this without knowing why.
 * The same text is `common.deletedAccount` in the dictionaries; a test keeps the two equal.
 */
export const deletedAccountName: Record<Locale, string> = {
  ar: "حساب محذوف",
  ckb: "هەژماری سڕاوە",
  en: "Deleted account",
};

/** `{ [field]: name }` with its translations, for an entity whose `field` holds a name. */
export function deletedName<F extends string>(field: F): Record<F, string> & { i18n: Partial<Record<Locale, Record<F, string>>> } {
  const named = (locale: Locale) => ({ [field]: deletedAccountName[locale] }) as Record<F, string>;
  return { ...named("en"), i18n: { ar: named("ar"), ckb: named("ckb") } };
}
