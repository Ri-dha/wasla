"use client";

import { useRouter } from "next/navigation";
import { useState } from "react";
import { FormError } from "@/components/FormBits";
import { Button } from "@/components/ui/button";
import { useI18n } from "@/i18n/I18nProvider";
import { useAuth } from "@/lib/auth/AuthProvider";
import { dashboardFor } from "@/lib/routes";

/**
 * Stands in for opening the emailed link (`useAuth().demo.verifyEmail()`). The verify-email page
 * renders it inside the "check your inbox" card, only in demo mode.
 */
export function DemoVerifyEmail() {
  const { t, tError, locale } = useI18n();
  const { demo, user, reloadUser } = useAuth();
  const router = useRouter();
  const [pending, setPending] = useState(false);
  const [error, setError] = useState<string | null>(null);

  if (!demo) return null;

  async function open() {
    if (!demo) return;
    setPending(true);
    setError(null);
    const result = await demo.verifyEmail();
    if (!result.ok) {
      setPending(false);
      setError(tError(result.problem.code));
      return;
    }
    await reloadUser();
    router.replace(dashboardFor(user?.role, locale));
    setPending(false);
  }

  return (
    <div className="flex w-full flex-col items-start gap-3 rounded-box border border-dashed border-base-300 bg-base-200 p-4">
      <div className="flex flex-wrap items-center gap-2">
        <span className="badge badge-neutral badge-sm">{t("common.demoBadge")}</span>
        <p className="text-sm text-base-content/70">{t("shellDemo.verifyIntro")}</p>
      </div>
      <FormError message={error} />
      <Button variant="outline" disabled={pending} onClick={() => void open()}>
        {pending && <span className="loading loading-spinner loading-sm" aria-hidden="true" />}
        {t("shellDemo.verifyOpen")}
      </Button>
    </div>
  );
}
