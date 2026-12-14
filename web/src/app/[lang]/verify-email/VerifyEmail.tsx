"use client";

import Link from "next/link";
import { useSearchParams } from "next/navigation";
import { useEffect, useRef, useState } from "react";
import { FormError } from "@/components/FormBits";
import { buttonVariants } from "@/components/ui/button";
import { Card, CardTitle } from "@/components/ui/card";
import { useI18n } from "@/i18n/I18nProvider";
import { api, type ApiProblem } from "@/lib/api/client";
import { useAuth } from "@/lib/auth/AuthProvider";

export function VerifyEmail() {
  const { t, tError, locale } = useI18n();
  const { status: authStatus, reloadUser } = useAuth();
  const token = useSearchParams().get("token");
  const [state, setState] = useState<"verifying" | "done" | "failed">(token ? "verifying" : "failed");
  const [problem, setProblem] = useState<ApiProblem | null>(null);
  const started = useRef(false);

  useEffect(() => {
    // Tokens are single use: make sure React's dev double-effect does not spend it twice.
    if (!token || started.current) return;
    started.current = true;
    void api.POST("/api/v1/auth/verify-email", { body: { token } }).then(({ data, error }) => {
      if (data) {
        setState("done");
      } else {
        setProblem(error as ApiProblem);
        setState("failed");
      }
    });
  }, [token]);

  useEffect(() => {
    if (state === "done" && authStatus === "signedIn") void reloadUser();
    // reloadUser changes with the token; one reload after success is enough.
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [state, authStatus]);

  return (
    <Card className="mx-auto w-full max-w-md space-y-4">
      <CardTitle>{t("verify.title")}</CardTitle>
      {state === "verifying" && <p className="text-base-content/70">{t("verify.verifying")}</p>}
      {state === "done" && <p>{t("verify.success")}</p>}
      {state === "failed" && <FormError message={token ? tError(problem?.code) : t("verify.missingToken")} />}
      {state !== "verifying" && (
        <Link
          href={`/${locale}/${authStatus === "signedIn" ? "dashboard" : "login"}`}
          className={buttonVariants()}
        >
          {t("verify.continue")}
        </Link>
      )}
    </Card>
  );
}
