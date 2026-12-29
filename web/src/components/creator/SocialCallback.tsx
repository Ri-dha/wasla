"use client";

import { useRouter, useSearchParams } from "next/navigation";
import { useEffect, useRef } from "react";
import { PageContainer } from "@/components/layout/PageContainer";
import { Card } from "@/components/ui/card";
import { useI18n } from "@/i18n/I18nProvider";
import { getDataSource, isDataError } from "@/lib/data";
import { routes } from "@/lib/routes";
import { PLATFORMS } from "./common";

/**
 * Where a platform sends the creator back after its own sign-in (THE-24), with `?code=` and
 * `?state=`. The page is signed in, so it hands both to the API, which finishes the connection,
 * and then returns to the profile editor with the outcome in the address.
 */
export function SocialCallback({ platform }: { platform: string }) {
  const { t, locale } = useI18n();
  const router = useRouter();
  const query = useSearchParams();
  const code = query.get("code");
  const state = query.get("state");
  const refused = query.get("error");
  const started = useRef(false);

  useEffect(() => {
    // The state works once: React's development double-effect must not spend it twice.
    if (started.current) return;
    started.current = true;
    const known = PLATFORMS.find((p) => p === platform);
    const back = (outcome: string) => router.replace(known ? routes.profilePlatforms(locale, known, outcome) : routes.profile(locale));
    if (!known) return back("generic");
    if (refused) return back("cancelled");
    if (!code || !state) return back("invalid_state");
    void getDataSource()
      .social.completeConnect(known, { code, state })
      .then(
        () => back("connected"),
        (reason) => back(isDataError(reason) ? reason.code : "generic"),
      );
  }, [platform, code, state, refused, locale, router]);

  return (
    <PageContainer className="max-w-[640px]">
      <Card className="flex-row items-center gap-3" role="status">
        <span aria-hidden="true" className="loading loading-sm loading-spinner text-primary" />
        <div>
          <p className="font-medium">{t("creatorConnect.finishing")}</p>
          <p className="text-sm text-base-content/70">{t("creatorConnect.finishingHint")}</p>
        </div>
      </Card>
    </PageContainer>
  );
}
