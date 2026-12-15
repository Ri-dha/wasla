"use client";

import { EmptyState } from "@/components/layout/EmptyState";
import { PageContainer } from "@/components/layout/PageContainer";
import { PageHeader } from "@/components/layout/PageHeader";
import { useI18n } from "@/i18n/I18nProvider";

/** Deals and disputes (/admin/deals). Read `?deal=<id>` with `useSearchParams()` to open one deal. Not built yet. */
export function AdminDeals() {
  const { t } = useI18n();
  return (
    <PageContainer>
      <PageHeader title={t("pages.adminDeals")} />
      <EmptyState title={t("adminCommon.comingSoon")} />
    </PageContainer>
  );
}
