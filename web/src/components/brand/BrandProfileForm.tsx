"use client";

import { EmptyState } from "@/components/layout/EmptyState";
import { PageContainer } from "@/components/layout/PageContainer";
import { PageHeader } from "@/components/layout/PageHeader";
import { useI18n } from "@/i18n/I18nProvider";

/** The brand's profile form (/profile). Not built yet. */
export function BrandProfileForm() {
  const { t } = useI18n();
  return (
    <PageContainer>
      <PageHeader title={t("pages.brandProfile")} />
      <EmptyState title={t("brandCommon.comingSoon")} />
    </PageContainer>
  );
}
