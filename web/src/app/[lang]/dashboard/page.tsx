"use client";

import { useState } from "react";
import { PageContainer } from "@/components/layout/PageContainer";
import { PageHeader } from "@/components/layout/PageHeader";
import { Money } from "@/components/shared/Money";
import { Button } from "@/components/ui/button";
import { Card, CardTitle } from "@/components/ui/card";
import { useI18n } from "@/i18n/I18nProvider";
import { useAuth } from "@/lib/auth/AuthProvider";
import { useRequireAuth } from "@/lib/auth/useRequireAuth";

export default function DashboardPage() {
  const { t, tError } = useI18n();
  const { resendVerification } = useAuth();
  const user = useRequireAuth();
  const [notice, setNotice] = useState<string | null>(null);

  if (!user) {
    return (
      <PageContainer>
        <p className="text-base-content/70">{t("common.loading")}</p>
      </PageContainer>
    );
  }

  const isBrand = user.role === "BRAND";

  return (
    <PageContainer>
      <PageHeader title={t("dashboard.welcome", { name: user.displayName ?? "" })} />

      {!user.emailVerified && (
        <div role="status" className="alert alert-warning alert-soft flex flex-wrap items-center justify-between gap-3">
          <p className="text-sm">{notice ?? t("dashboard.verifyBanner")}</p>
          <Button
            variant="outline"
            size="sm"
            onClick={async () => {
              const result = await resendVerification();
              setNotice(result.ok ? t("dashboard.resent") : tError(result.problem.code));
            }}
          >
            {t("dashboard.resend")}
          </Button>
        </div>
      )}

      <Card className="space-y-3">
        <CardTitle>{t("dashboard.title")}</CardTitle>
        <dl className="grid grid-cols-[max-content_1fr] gap-x-6 gap-y-2 text-sm">
          <dt className="text-base-content/70">{t("dashboard.accountType")}</dt>
          <dd>{isBrand ? t("auth.roleBrand") : t("auth.roleCreator")}</dd>
          <dt className="text-base-content/70">{t("auth.email")}</dt>
          <dd>
            <bdi dir="ltr">{user.email}</bdi>
          </dd>
          <dt className="text-base-content/70">{t("dashboard.sampleBudget")}</dt>
          <dd>
            <Money amount={2_500_000} />
          </dd>
        </dl>
        <p className="text-base-content/70">{isBrand ? t("dashboard.brandNext") : t("dashboard.creatorNext")}</p>
      </Card>
    </PageContainer>
  );
}
