"use client";

import { EmptyState } from "@/components/layout/EmptyState";
import { PageContainer } from "@/components/layout/PageContainer";
import { PageHeader } from "@/components/layout/PageHeader";
import { useI18n } from "@/i18n/I18nProvider";

/** Open campaigns a creator can apply to (/campaigns). Not built yet. */
export function CampaignBrowse() {
  const { t } = useI18n();
  return (
    <PageContainer>
      <PageHeader title={t("pages.campaignBrowse")} />
      <EmptyState title={t("creatorCommon.comingSoon")} />
    </PageContainer>
  );
}
