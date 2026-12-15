"use client";

import { EmptyState } from "@/components/layout/EmptyState";
import { PageContainer } from "@/components/layout/PageContainer";
import { PageHeader } from "@/components/layout/PageHeader";
import { useI18n } from "@/i18n/I18nProvider";

/** Every payment across the user's deals (/payments). Not built yet. */
export function PaymentsPage() {
  const { t } = useI18n();
  return (
    <PageContainer>
      <PageHeader title={t("pages.payments")} />
      <EmptyState title={t("dealsCommon.comingSoon")} />
    </PageContainer>
  );
}
