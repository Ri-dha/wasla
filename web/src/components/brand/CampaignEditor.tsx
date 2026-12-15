"use client";

import { EmptyState } from "@/components/layout/EmptyState";
import { PageContainer } from "@/components/layout/PageContainer";
import { PageHeader } from "@/components/layout/PageHeader";
import { useI18n } from "@/i18n/I18nProvider";

/** Create a campaign (/campaigns/new, no `campaignId`) or edit one (/campaigns/[id]/edit). Not built yet. */
export function CampaignEditor({ campaignId }: { campaignId?: string }) {
  const { t } = useI18n();
  return (
    <PageContainer>
      <PageHeader title={t(campaignId ? "pages.campaignEdit" : "pages.campaignNew")} description={campaignId && <bdi dir="ltr">{campaignId}</bdi>} />
      <EmptyState title={t("brandCommon.comingSoon")} />
    </PageContainer>
  );
}
