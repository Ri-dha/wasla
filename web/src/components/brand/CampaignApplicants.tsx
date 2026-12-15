"use client";

import { EmptyState } from "@/components/layout/EmptyState";
import { PageContainer } from "@/components/layout/PageContainer";
import { PageHeader } from "@/components/layout/PageHeader";
import { useI18n } from "@/i18n/I18nProvider";

/** A campaign and its applicants, as the brand sees it (/campaigns/[id]). Not built yet. */
export function CampaignApplicants({ campaignId }: { campaignId: string }) {
  const { t } = useI18n();
  return (
    <PageContainer>
      <PageHeader title={t("pages.campaignApplicants")} description={<bdi dir="ltr">{campaignId}</bdi>} />
      <EmptyState title={t("brandCommon.comingSoon")} />
    </PageContainer>
  );
}
