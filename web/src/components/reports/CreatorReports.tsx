"use client";

import { EmptyState } from "@/components/layout/EmptyState";
import { PageContainer } from "@/components/layout/PageContainer";
import { PageHeader } from "@/components/layout/PageHeader";
import { useI18n } from "@/i18n/I18nProvider";

/** The creator's reports (/reports). Not built yet. */
export function CreatorReports() {
  const { t } = useI18n();
  return (
    <PageContainer>
      <PageHeader title={t("pages.creatorReports")} />
      <EmptyState title={t("reportsCommon.comingSoon")} />
    </PageContainer>
  );
}
