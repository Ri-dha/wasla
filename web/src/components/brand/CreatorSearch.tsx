"use client";

import { EmptyState } from "@/components/layout/EmptyState";
import { PageContainer } from "@/components/layout/PageContainer";
import { PageHeader } from "@/components/layout/PageHeader";
import { useI18n } from "@/i18n/I18nProvider";

/** Find creators (/creators), for brands and admins. Not built yet. */
export function CreatorSearch() {
  const { t } = useI18n();
  return (
    <PageContainer>
      <PageHeader title={t("pages.creatorSearch")} />
      <EmptyState title={t("brandCommon.comingSoon")} />
    </PageContainer>
  );
}
