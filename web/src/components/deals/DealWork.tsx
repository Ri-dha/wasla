"use client";

import { EmptyState } from "@/components/layout/EmptyState";
import { PageContainer } from "@/components/layout/PageContainer";
import { PageHeader } from "@/components/layout/PageHeader";
import { useI18n } from "@/i18n/I18nProvider";

/** A deal's deliverables and payments tab (/deals/[id]/work). Not built yet. */
export function DealWork({ dealId }: { dealId: string }) {
  const { t } = useI18n();
  return (
    <PageContainer>
      <PageHeader title={t("pages.dealWork")} description={<bdi dir="ltr">{dealId}</bdi>} />
      <EmptyState title={t("dealsCommon.comingSoon")} />
    </PageContainer>
  );
}
