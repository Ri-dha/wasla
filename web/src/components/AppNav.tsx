"use client";

import Link from "next/link";
import { usePathname } from "next/navigation";
import { LanguageSwitcher } from "@/components/LanguageSwitcher";
import { BellIcon, SignOutIcon } from "@/components/shared/icons";
import { InitialsAvatar } from "@/components/shared/InitialsAvatar";
import { buttonVariants } from "@/components/ui/button";
import type { Locale } from "@/i18n/config";
import { useI18n, type I18nKey } from "@/i18n/I18nProvider";
import { useAuth } from "@/lib/auth/AuthProvider";
import { dashboardFor, routes, type Role } from "@/lib/routes";
import { cn } from "@/lib/utils";

type NavLink = { label: I18nKey; href: (lang: Locale) => string };

const publicLinks: NavLink[] = [
  { label: "nav.howItWorks", href: routes.howItWorks },
  { label: "nav.forBrands", href: routes.forBrands },
  { label: "nav.forCreators", href: routes.forCreators },
];

const roleLinks: Record<Role, NavLink[]> = {
  BRAND: [
    { label: "nav.dashboard", href: routes.dashboard },
    { label: "nav.campaigns", href: routes.campaigns },
    { label: "nav.findCreators", href: routes.creators },
    { label: "nav.deals", href: routes.deals },
    { label: "nav.payments", href: routes.payments },
    { label: "nav.reports", href: routes.reports },
  ],
  CREATOR: [
    { label: "nav.dashboard", href: routes.dashboard },
    { label: "nav.campaigns", href: routes.campaigns },
    { label: "nav.applications", href: routes.applications },
    { label: "nav.deals", href: routes.deals },
    { label: "nav.payments", href: routes.payments },
    { label: "nav.reports", href: routes.reports },
    { label: "nav.profile", href: routes.profile },
  ],
  ADMIN: [
    { label: "nav.overview", href: routes.admin },
    { label: "nav.users", href: routes.adminUsers },
    { label: "nav.deals", href: routes.adminDeals },
    { label: "nav.reports", href: routes.adminReports },
  ],
};

/** The link whose path is the longest prefix of the current path, so /admin/users is not also /admin. */
function activeHref(pathname: string, hrefs: string[]): string | undefined {
  return hrefs
    .filter((href) => !href.includes("#") && (pathname === href || pathname.startsWith(`${href}/`)))
    .sort((a, b) => b.length - a.length)[0];
}

/** The top bar: public links when signed out, the role's links when signed in. */
export function AppNav() {
  const { t, locale } = useI18n();
  const { status, user, logout } = useAuth();
  const pathname = usePathname();

  const signedIn = status === "signedIn" && !!user;
  const role = signedIn ? user.role : undefined;
  const links = role ? roleLinks[role] : status === "signedOut" ? publicLinks : [];
  const hrefs = links.map((link) => link.href(locale));
  const active = activeHref(pathname, hrefs);

  return (
    <header className="flex flex-wrap items-center gap-x-5 gap-y-1 border-b border-base-300 bg-base-100 px-4 py-2 sm:px-6">
      <Link
        href={signedIn ? dashboardFor(role, locale) : routes.home(locale)}
        className="inline-flex min-h-11 items-center gap-2 text-xl font-extrabold text-primary"
      >
        {t("common.appName")}
        {role === "ADMIN" && (
          <span className="badge badge-neutral badge-sm">{t("nav.adminBadge")}</span>
        )}
      </Link>

      <nav
        aria-label={t("nav.main")}
        className="order-last w-full overflow-x-auto lg:order-none lg:w-auto lg:flex-1"
      >
        <ul className="flex gap-0.5 lg:flex-wrap">
          {links.map((link, i) => (
            <li key={link.label}>
              <Link
                href={hrefs[i]}
                aria-current={hrefs[i] === active ? "page" : undefined}
                className={cn(
                  "inline-flex min-h-11 items-center rounded-lg px-3 py-2 font-medium whitespace-nowrap",
                  hrefs[i] === active
                    ? "bg-primary/10 text-primary"
                    : "text-base-content/70 hover:bg-base-200 hover:text-base-content",
                )}
              >
                {t(link.label)}
              </Link>
            </li>
          ))}
        </ul>
      </nav>

      <div className="ms-auto flex flex-wrap items-center gap-2">
        <LanguageSwitcher />
        {signedIn ? (
          <>
            <Link
              href={routes.notifications(locale)}
              aria-label={t("nav.notifications")}
              aria-current={pathname === routes.notifications(locale) ? "page" : undefined}
              className={buttonVariants({ variant: "ghost", className: "btn-circle" })}
            >
              <BellIcon />
            </Link>
            <Link
              href={routes.settings(locale)}
              aria-label={t("nav.account")}
              aria-current={pathname === routes.settings(locale) ? "page" : undefined}
              className="rounded-full"
            >
              <InitialsAvatar
                name={user.displayName ?? user.email ?? ""}
                shape={role === "BRAND" ? "brand" : "person"}
              />
            </Link>
            <button
              type="button"
              aria-label={t("common.signOut")}
              title={t("common.signOut")}
              className={buttonVariants({ variant: "ghost", className: "btn-circle" })}
              onClick={() => void logout(routes.home(locale))}
            >
              <SignOutIcon />
            </button>
          </>
        ) : status === "signedOut" ? (
          <>
            <Link href={routes.login(locale)} className={buttonVariants({ variant: "ghost" })}>
              {t("common.signIn")}
            </Link>
            <Link href={routes.signup(locale)} className={buttonVariants()}>
              {t("common.signUp")}
            </Link>
          </>
        ) : null}
      </div>
    </header>
  );
}
