"use client";

import { EmptyState } from "@/components/layout/EmptyState";
import { PageContainer } from "@/components/layout/PageContainer";
import { PageHeader } from "@/components/layout/PageHeader";
import { useI18n } from "@/i18n/I18nProvider";

/** The creator's applications and invitations (/applications). Not built yet. */
export function MyApplications() {
  const { t } = useI18n();
  return (
    <PageContainer>
      <PageHeader title={t("pages.applications")} />
      <EmptyState title={t("creatorCommon.comingSoon")} />
    </PageContainer>
  );
}
