"use client";

import { Suspense, type ReactNode } from "react";
import { useRequireAuth } from "@/lib/auth/useRequireAuth";
import type { Role } from "@/lib/routes";
import { PageLoading } from "./PageLoading";

/**
 * The guard every signed-in route file uses: shows the page that belongs to the signed-in user's
 * role. `any` is the page for every role that has none of its own.
 *
 *   <RoleSwitch brand={<BrandCampaigns />} creator={<CampaignBrowse />} />
 *
 * Signed-out visitors go to the login page; a role with no page here goes to its own dashboard
 * (an admin to /admin). While the session loads, or a redirect is under way, it shows a loading
 * state. The page sits inside a Suspense boundary, so it may call `useSearchParams()`.
 */
export function RoleSwitch({
  brand,
  creator,
  admin,
  any,
}: {
  brand?: ReactNode;
  creator?: ReactNode;
  admin?: ReactNode;
  any?: ReactNode;
}) {
  const pages: Record<Role, ReactNode> = {
    BRAND: brand ?? any,
    CREATOR: creator ?? any,
    ADMIN: admin ?? any,
  };
  const allowed = (Object.keys(pages) as Role[]).filter((role) => pages[role] != null);
  const user = useRequireAuth({ role: allowed });
  const page = user?.role ? pages[user.role as Role] : null;

  if (page == null) return <PageLoading />;
  return <Suspense fallback={<PageLoading />}>{page}</Suspense>;
}
