"use client";

import { useRouter } from "next/navigation";
import { useEffect, useState } from "react";
import { Button } from "@/components/ui/button";
import { Card, CardTitle } from "@/components/ui/card";
import { useI18n } from "@/i18n/I18nProvider";
import { useAuth } from "@/lib/auth/AuthProvider";
import { formatIqd } from "@/lib/money";

export default function DashboardPage() {
  const { t, tError, locale } = useI18n();
  const { status, user, resendVerification } = useAuth();
  const router = useRouter();
  const [notice, setNotice] = useState<string | null>(null);

  useEffect(() => {
    if (status === "signedOut") router.replace(`/${locale}/login`);
  }, [status, router, locale]);

  if (status !== "signedIn" || !user) {
    return <p className="text-muted-foreground">{t("common.loading")}</p>;
  }

  const isBrand = user.role === "BRAND";

  return (
    <div className="space-y-6">
      <h1 className="text-3xl font-bold">{t("dashboard.welcome", { name: user.displayName ?? "" })}</h1>

      {!user.emailVerified && (
        <div className="flex flex-wrap items-center justify-between gap-3 rounded-md border border-amber-300 bg-accent p-4">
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
          <dt className="text-muted-foreground">{t("dashboard.accountType")}</dt>
          <dd>{isBrand ? t("auth.roleBrand") : t("auth.roleCreator")}</dd>
          <dt className="text-muted-foreground">{t("auth.email")}</dt>
          <dd>
            <bdi dir="ltr">{user.email}</bdi>
          </dd>
          <dt className="text-muted-foreground">{t("dashboard.sampleBudget")}</dt>
          <dd>{formatIqd(2_500_000, locale)}</dd>
        </dl>
        <p className="text-muted-foreground">{isBrand ? t("dashboard.brandNext") : t("dashboard.creatorNext")}</p>
      </Card>
    </div>
  );
}
