"use client";

import { EmptyState } from "@/components/layout/EmptyState";
import { PageContainer } from "@/components/layout/PageContainer";
import { PageHeader } from "@/components/layout/PageHeader";
import { useI18n } from "@/i18n/I18nProvider";

/** The brand's own campaigns (/campaigns). Not built yet. */
export function BrandCampaigns() {
  const { t } = useI18n();
  return (
    <PageContainer>
      <PageHeader title={t("pages.brandCampaigns")} />
      <EmptyState title={t("brandCommon.comingSoon")} />
    </PageContainer>
  );
}
