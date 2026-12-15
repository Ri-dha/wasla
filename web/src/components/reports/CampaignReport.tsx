"use client";

import { EmptyState } from "@/components/layout/EmptyState";
import { PageContainer } from "@/components/layout/PageContainer";
import { PageHeader } from "@/components/layout/PageHeader";
import { useI18n } from "@/i18n/I18nProvider";

/** One campaign's report for its brand (/reports/campaigns/[id]). Not built yet. */
export function CampaignReport({ campaignId }: { campaignId: string }) {
  const { t } = useI18n();
  return (
    <PageContainer>
      <PageHeader title={t("pages.campaignReport")} description={<bdi dir="ltr">{campaignId}</bdi>} />
      <EmptyState title={t("reportsCommon.comingSoon")} />
    </PageContainer>
  );
}
