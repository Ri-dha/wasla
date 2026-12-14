import type { Locale } from "@/i18n/config";

/**
 * Wasla stores money as whole Iraqi dinars (IQD has no minor unit in practice), so amounts are
 * integers and are shown without decimals.
 */
export function formatIqd(amount: number, locale: Locale): string {
  return new Intl.NumberFormat(locale === "ckb" ? "ckb-IQ" : `${locale}-IQ`, {
    style: "currency",
    currency: "IQD",
    maximumFractionDigits: 0,
    minimumFractionDigits: 0,
  }).format(amount);
}
