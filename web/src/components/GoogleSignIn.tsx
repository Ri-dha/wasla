"use client";

import { useId } from "react";
import { Button } from "@/components/ui/button";
import { useI18n } from "@/i18n/I18nProvider";

/**
 * The "or continue with Google" block under a sign-up or log-in form. Google sign-in is not built
 * yet (rest of THE-10), so the button is disabled and says so.
 */
export function GoogleSignIn() {
  const { t } = useI18n();
  const hintId = useId();
  return (
    <>
      <div className="divider my-0">{t("auth.or")}</div>
      <div className="space-y-2">
        <Button variant="outline" block disabled aria-describedby={hintId}>
          {t("auth.google")}
        </Button>
        <p id={hintId} className="text-center text-sm text-base-content/70">
          {t("auth.googleSoon")}
        </p>
      </div>
    </>
  );
}
