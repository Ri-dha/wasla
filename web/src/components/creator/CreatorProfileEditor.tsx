"use client";

import { EmptyState } from "@/components/layout/EmptyState";
import { PageContainer } from "@/components/layout/PageContainer";
import { PageHeader } from "@/components/layout/PageHeader";
import { useI18n } from "@/i18n/I18nProvider";

/** The creator's own profile editor (/profile). Not built yet. */
export function CreatorProfileEditor() {
  const { t } = useI18n();
  return (
    <PageContainer>
      <PageHeader title={t("pages.creatorProfileEdit")} />
      <EmptyState title={t("creatorCommon.comingSoon")} />
    </PageContainer>
  );
}
