"use client";

import { EmptyState } from "@/components/layout/EmptyState";
import { PageContainer } from "@/components/layout/PageContainer";
import { PageHeader } from "@/components/layout/PageHeader";
import { useI18n } from "@/i18n/I18nProvider";

/** Account settings (/settings). Not built yet. */
export function SettingsPage() {
  const { t } = useI18n();
  return (
    <PageContainer>
      <PageHeader title={t("pages.settings")} />
      <EmptyState title={t("shellCommon.comingSoon")} />
    </PageContainer>
  );
}
