import type { Locale } from "@/i18n/config";

export type Role = "BRAND" | "CREATOR" | "ADMIN";

/**
 * Every path the website links to, in one place. Each takes the locale, because all pages live
 * under /{lang}. Some of these pages are not built yet.
 */
export const routes = {
  home: (lang: Locale) => `/${lang}`,
  howItWorks: (lang: Locale) => `/${lang}#how`,
  forBrands: (lang: Locale) => `/${lang}#brands`,
  forCreators: (lang: Locale) => `/${lang}#creators`,
  login: (lang: Locale) => `/${lang}/login`,
  signup: (lang: Locale) => `/${lang}/signup`,
  /** Sign-up with the role already chosen. */
  signupAs: (lang: Locale, role: "BRAND" | "CREATOR") => `/${lang}/signup?role=${role}`,
  verifyEmail: (lang: Locale) => `/${lang}/verify-email`,
  forgotPassword: (lang: Locale) => `/${lang}/forgot-password`,
  resetPassword: (lang: Locale) => `/${lang}/reset-password`,
  privacy: (lang: Locale) => `/${lang}/legal/privacy`,
  terms: (lang: Locale) => `/${lang}/legal/terms`,

  dashboard: (lang: Locale) => `/${lang}/dashboard`,
  campaigns: (lang: Locale) => `/${lang}/campaigns`,
  creators: (lang: Locale) => `/${lang}/creators`,
  applications: (lang: Locale) => `/${lang}/applications`,
  deals: (lang: Locale) => `/${lang}/deals`,
  payments: (lang: Locale) => `/${lang}/payments`,
  reports: (lang: Locale) => `/${lang}/reports`,
  profile: (lang: Locale) => `/${lang}/profile`,
  notifications: (lang: Locale) => `/${lang}/notifications`,
  settings: (lang: Locale) => `/${lang}/settings`,

  admin: (lang: Locale) => `/${lang}/admin`,
  adminUsers: (lang: Locale) => `/${lang}/admin/users`,
  adminDeals: (lang: Locale) => `/${lang}/admin/deals`,
  adminReports: (lang: Locale) => `/${lang}/admin/reports`,
} as const;

/** Where a signed-in user of this role lands. */
export function dashboardFor(role: Role | undefined, lang: Locale): string {
  return role === "ADMIN" ? routes.admin(lang) : routes.dashboard(lang);
}
