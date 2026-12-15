"use client";

import { EmptyState } from "@/components/layout/EmptyState";
import { PageContainer } from "@/components/layout/PageContainer";
import { PageHeader } from "@/components/layout/PageHeader";
import { useI18n } from "@/i18n/I18nProvider";

/** The admin's overview (/admin). Not built yet. */
export function AdminOverview() {
  const { t } = useI18n();
  return (
    <PageContainer>
      <PageHeader title={t("pages.adminOverview")} />
      <EmptyState title={t("adminCommon.comingSoon")} />
    </PageContainer>
  );
}
