import type { Locale } from "@/i18n/config";

export type Role = "BRAND" | "CREATOR" | "ADMIN";

/**
 * Every path the website links to, in one place. Each takes the locale, because all pages live
 * under /{lang}.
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
  /** Where the link mailed to a new email address lands, with `?token=`. */
  confirmEmail: (lang: Locale) => `/${lang}/confirm-email`,
  forgotPassword: (lang: Locale) => `/${lang}/forgot-password`,
  resetPassword: (lang: Locale) => `/${lang}/reset-password`,
  privacy: (lang: Locale) => `/${lang}/legal/privacy`,
  terms: (lang: Locale) => `/${lang}/legal/terms`,

  dashboard: (lang: Locale) => `/${lang}/dashboard`,
  campaigns: (lang: Locale) => `/${lang}/campaigns`,
  campaignNew: (lang: Locale) => `/${lang}/campaigns/new`,
  /** The brand's applicants page, or the creator's detail-and-apply page. */
  campaign: (lang: Locale, id: string) => `/${lang}/campaigns/${encodeURIComponent(id)}`,
  campaignEdit: (lang: Locale, id: string) => `/${lang}/campaigns/${encodeURIComponent(id)}/edit`,
  creators: (lang: Locale) => `/${lang}/creators`,
  /** A creator's public profile, by public handle. Open to signed-out visitors. */
  creator: (lang: Locale, handle: string) => `/${lang}/creators/${encodeURIComponent(handle)}`,
  applications: (lang: Locale) => `/${lang}/applications`,
  deals: (lang: Locale) => `/${lang}/deals`,
  /** A deal's terms tab. */
  deal: (lang: Locale, id: string) => `/${lang}/deals/${encodeURIComponent(id)}`,
  dealWork: (lang: Locale, id: string) => `/${lang}/deals/${encodeURIComponent(id)}/work`,
  dealMessages: (lang: Locale, id: string) => `/${lang}/deals/${encodeURIComponent(id)}/messages`,
  payments: (lang: Locale) => `/${lang}/payments`,
  reports: (lang: Locale) => `/${lang}/reports`,
  campaignReport: (lang: Locale, id: string) => `/${lang}/reports/campaigns/${encodeURIComponent(id)}`,
  profile: (lang: Locale) => `/${lang}/profile`,
  /**
   * The creator's profile editor at its connected platforms, with how a platform sign-in ended:
   * `outcome` is "connected" or the code it failed with.
   */
  profilePlatforms: (lang: Locale, platform: string, outcome: string) =>
    `/${lang}/profile?platform=${encodeURIComponent(platform)}&connect=${encodeURIComponent(outcome)}#platforms`,
  /** Where a platform sends the creator back after its sign-in, with `?code=` and `?state=`. */
  socialCallback: (lang: Locale, platform: string) => `/${lang}/social/callback/${encodeURIComponent(platform)}`,
  notifications: (lang: Locale) => `/${lang}/notifications`,
  settings: (lang: Locale) => `/${lang}/settings`,

  admin: (lang: Locale) => `/${lang}/admin`,
  adminUsers: (lang: Locale) => `/${lang}/admin/users`,
  adminDeals: (lang: Locale) => `/${lang}/admin/deals`,
  adminReports: (lang: Locale) => `/${lang}/admin/reports`,
  /** The admin deals page with one deal open. */
  adminDeal: (lang: Locale, id: string) => `/${lang}/admin/deals?deal=${encodeURIComponent(id)}`,
  /** The admin users page with one user open. */
  adminUser: (lang: Locale, id: string) => `/${lang}/admin/users?user=${encodeURIComponent(id)}`,
} as const;

/** Where a signed-in user of this role lands. */
export function dashboardFor(role: Role | undefined, lang: Locale): string {
  return role === "ADMIN" ? routes.admin(lang) : routes.dashboard(lang);
}
