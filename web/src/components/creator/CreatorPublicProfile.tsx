"use client";

import { EmptyState } from "@/components/layout/EmptyState";
import { PageContainer } from "@/components/layout/PageContainer";
import { PageHeader } from "@/components/layout/PageHeader";
import { useI18n } from "@/i18n/I18nProvider";

/** A creator's public profile (/creators/[handle]). Anyone can open it, signed in or not, so it has no auth guard. Not built yet. */
export function CreatorPublicProfile({ handle }: { handle: string }) {
  const { t } = useI18n();
  return (
    <PageContainer>
      <PageHeader title={t("pages.creatorPublicProfile")} description={<bdi dir="ltr">{handle}</bdi>} />
      <EmptyState title={t("creatorCommon.comingSoon")} />
    </PageContainer>
  );
}
