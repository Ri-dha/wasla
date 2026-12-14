"use client";

import { useRouter } from "next/navigation";
import { useEffect } from "react";
import type { UserView } from "@/lib/api/client";
import { useI18n } from "@/i18n/I18nProvider";
import { dashboardFor, routes, type Role } from "@/lib/routes";
import { useAuth } from "./AuthProvider";

/**
 * Guards a signed-in page. Signed-out visitors go to the login page; a user whose role is not
 * allowed goes to their own dashboard. Returns the user once they may see the page, and null
 * until then (while the session loads or a redirect is under way), so render a loading state for null.
 *
 * This only hides pages in the browser. The API decides what a user may read or change.
 */
export function useRequireAuth({ role }: { role?: Role | Role[] } = {}): UserView | null {
  const { status, user } = useAuth();
  const { locale } = useI18n();
  const router = useRouter();

  // A string, so an array written inline by the caller does not re-run the effect on every render.
  const allowed = role ? [role].flat().join(",") : "";
  const userRole = user?.role;
  const signedIn = status === "signedIn" && !!user;
  const wrongRole = signedIn && allowed !== "" && !(userRole && allowed.split(",").includes(userRole));

  useEffect(() => {
    if (status === "signedOut") router.replace(routes.login(locale));
    else if (wrongRole) router.replace(dashboardFor(userRole, locale));
  }, [status, wrongRole, userRole, locale, router]);

  return signedIn && !wrongRole ? user : null;
}
