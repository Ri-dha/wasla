"use client";

import { EmptyState } from "@/components/layout/EmptyState";
import { PageContainer } from "@/components/layout/PageContainer";
import { PageHeader } from "@/components/layout/PageHeader";
import { useI18n } from "@/i18n/I18nProvider";

/** The brand's reports (/reports). Not built yet. */
export function BrandReports() {
  const { t } = useI18n();
  return (
    <PageContainer>
      <PageHeader title={t("pages.brandReports")} />
      <EmptyState title={t("reportsCommon.comingSoon")} />
    </PageContainer>
  );
}
