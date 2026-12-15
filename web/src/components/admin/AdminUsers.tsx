"use client";

import { EmptyState } from "@/components/layout/EmptyState";
import { PageContainer } from "@/components/layout/PageContainer";
import { PageHeader } from "@/components/layout/PageHeader";
import { useI18n } from "@/i18n/I18nProvider";

/** Users and account reviews (/admin/users). Read `?user=<id>` with `useSearchParams()` to open one user. Not built yet. */
export function AdminUsers() {
  const { t } = useI18n();
  return (
    <PageContainer>
      <PageHeader title={t("pages.adminUsers")} />
      <EmptyState title={t("adminCommon.comingSoon")} />
    </PageContainer>
  );
}
