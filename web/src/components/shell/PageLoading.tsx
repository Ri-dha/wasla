"use client";

import { PageContainer } from "@/components/layout/PageContainer";
import { useI18n } from "@/i18n/I18nProvider";

/** What a signed-in page shows while the session, or the page's address, is still being read. */
export function PageLoading() {
  const { t } = useI18n();
  return (
    <PageContainer>
      <p role="status" className="text-base-content/70">
        {t("common.loading")}
      </p>
    </PageContainer>
  );
}
