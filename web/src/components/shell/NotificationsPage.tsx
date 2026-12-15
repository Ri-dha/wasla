"use client";

import { EmptyState } from "@/components/layout/EmptyState";
import { PageContainer } from "@/components/layout/PageContainer";
import { PageHeader } from "@/components/layout/PageHeader";
import { useI18n } from "@/i18n/I18nProvider";

/** The signed-in user's notifications (/notifications). Not built yet. */
export function NotificationsPage() {
  const { t } = useI18n();
  return (
    <PageContainer>
      <PageHeader title={t("pages.notifications")} />
      <EmptyState title={t("shellCommon.comingSoon")} />
    </PageContainer>
  );
}
