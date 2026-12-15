"use client";

import { EmptyState } from "@/components/layout/EmptyState";
import { PageContainer } from "@/components/layout/PageContainer";
import { PageHeader } from "@/components/layout/PageHeader";
import { useI18n } from "@/i18n/I18nProvider";

/** The brand's dashboard (/dashboard). Not built yet. */
export function BrandDashboard() {
  const { t } = useI18n();
  return (
    <PageContainer>
      <PageHeader title={t("pages.brandDashboard")} />
      <EmptyState title={t("brandCommon.comingSoon")} />
    </PageContainer>
  );
}
