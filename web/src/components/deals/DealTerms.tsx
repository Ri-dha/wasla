"use client";

import { EmptyState } from "@/components/layout/EmptyState";
import { PageContainer } from "@/components/layout/PageContainer";
import { PageHeader } from "@/components/layout/PageHeader";
import { useI18n } from "@/i18n/I18nProvider";

/** A deal's terms tab (/deals/[id]). Not built yet. */
export function DealTerms({ dealId }: { dealId: string }) {
  const { t } = useI18n();
  return (
    <PageContainer>
      <PageHeader title={t("pages.dealTerms")} description={<bdi dir="ltr">{dealId}</bdi>} />
      <EmptyState title={t("dealsCommon.comingSoon")} />
    </PageContainer>
  );
}
