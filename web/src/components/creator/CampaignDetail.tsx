"use client";

import { EmptyState } from "@/components/layout/EmptyState";
import { PageContainer } from "@/components/layout/PageContainer";
import { PageHeader } from "@/components/layout/PageHeader";
import { useI18n } from "@/i18n/I18nProvider";

/** A campaign's detail and apply form, as a creator sees it (/campaigns/[id]). Not built yet. */
export function CampaignDetail({ campaignId }: { campaignId: string }) {
  const { t } = useI18n();
  return (
    <PageContainer>
      <PageHeader title={t("pages.campaignDetail")} description={<bdi dir="ltr">{campaignId}</bdi>} />
      <EmptyState title={t("creatorCommon.comingSoon")} />
    </PageContainer>
  );
}
