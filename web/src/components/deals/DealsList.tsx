"use client";

import { EmptyState } from "@/components/layout/EmptyState";
import { PageContainer } from "@/components/layout/PageContainer";
import { PageHeader } from "@/components/layout/PageHeader";
import { useI18n } from "@/i18n/I18nProvider";

/** The signed-in brand's or creator's deals (/deals). Not built yet. */
export function DealsList() {
  const { t } = useI18n();
  return (
    <PageContainer>
      <PageHeader title={t("pages.deals")} />
      <EmptyState title={t("dealsCommon.comingSoon")} />
    </PageContainer>
  );
}
