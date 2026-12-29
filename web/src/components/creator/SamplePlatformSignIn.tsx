"use client";

import { useRouter, useSearchParams } from "next/navigation";
import { useId, useState, type FormEvent } from "react";
import { EmptyState } from "@/components/layout/EmptyState";
import { PageContainer } from "@/components/layout/PageContainer";
import { PageHeader } from "@/components/layout/PageHeader";
import { Button } from "@/components/ui/button";
import { Card } from "@/components/ui/card";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { useI18n } from "@/i18n/I18nProvider";
import { getDataSource, type Platform } from "@/lib/data";
import { useData } from "@/lib/data/hooks";
import { useCreatorStats } from "@/lib/data/platforms";
import { routes } from "@/lib/routes";
import { ErrorNotice, LoadingBlocks, PLATFORMS, platformKey, useFormat } from "./common";

const ACCOUNT_NAME = /^[a-z0-9][a-z0-9._-]{1,29}$/;

/**
 * The sign-in page of the sample platform (THE-24), in place of Instagram's, TikTok's or YouTube's
 * own while their adapters are not built. It exists only where the API serves that platform with
 * its development-only adapter. Choosing an account sends the browser back to Wasla with a code,
 * as a real platform does.
 */
export function SamplePlatformSignIn() {
  const { t, locale } = useI18n();
  const format = useFormat();
  const router = useRouter();
  const query = useSearchParams();
  const stats = useCreatorStats();
  const platform = PLATFORMS.find((p) => p === query.get("platform"));
  const state = query.get("state");
  const simulated = !!platform && stats.platforms.some((option) => option.platform === platform && option.simulated);
  const samples = useData(simulated ? `sample-accounts:${platform}` : null, () => getDataSource().social.sampleAccounts(platform as Platform), [platform]);
  const [own, setOwn] = useState("");
  const [leaving, setLeaving] = useState(false);
  const ownId = useId();

  if (!stats.ready) {
    return (
      <PageContainer className="max-w-[640px]">
        <LoadingBlocks rows={3} />
      </PageContainer>
    );
  }
  if (!platform || !state || !simulated) {
    return (
      <PageContainer className="max-w-[640px]">
        <EmptyState title={t("creatorConnect.devUnavailableTitle")} description={t("creatorConnect.devUnavailableBody")} />
      </PageContainer>
    );
  }

  const name = t(platformKey(platform));
  const back = (params: Record<string, string>) => {
    setLeaving(true);
    router.push(`${routes.socialCallback(locale, platform)}?${new URLSearchParams({ ...params, state })}`);
  };
  const signInAs = (key: string) => back({ code: `fake.${key}` });
  const ownName = own.trim().replace(/^@/, "").toLowerCase();
  const submitOwn = (event: FormEvent) => {
    event.preventDefault();
    if (ACCOUNT_NAME.test(ownName)) signInAs(ownName);
  };

  return (
    <PageContainer className="max-w-[640px]">
      <PageHeader title={t("creatorConnect.devTitle", { platform: name })} description={t("creatorConnect.devIntro", { platform: name })} />
      <ErrorNotice error={samples.error} />
      {!samples.data && samples.loading && <LoadingBlocks rows={3} />}
      {(samples.data ?? []).map((account) => (
        <Card key={account.key} className="flex-row flex-wrap items-center justify-between gap-3 p-4">
          <div className="min-w-0 flex-[1_1_240px]">
            <h2 className="font-semibold">
              <bdi dir="ltr">{account.handle}</bdi>
            </h2>
            <p className="text-sm text-base-content/70">
              {t("creatorConnect.devFollowers", { count: format.number(account.followers) })} · {t(`creatorConnect.devBehaviour_${account.behaviour}`)}
            </p>
          </div>
          <Button size="sm" disabled={leaving} aria-label={t("creatorConnect.devChoose", { handle: account.handle })} onClick={() => signInAs(account.key)}>
            {t("creatorConnect.devSignIn")}
          </Button>
        </Card>
      ))}
      <Card className="gap-3 p-4">
        <h2 className="font-semibold">{t("creatorConnect.devOwnTitle")}</h2>
        <form onSubmit={submitOwn} className="flex flex-col gap-3">
          <div className="space-y-2">
            <Label htmlFor={ownId}>{t("creatorConnect.devOwnHandle")}</Label>
            <Input id={ownId} dir="ltr" value={own} maxLength={31} autoComplete="off" aria-describedby={`${ownId}-hint`} onChange={(event) => setOwn(event.target.value)} />
            <p id={`${ownId}-hint`} className="text-sm text-base-content/70">
              {t("creatorConnect.devOwnHint")}
            </p>
          </div>
          <Button type="submit" variant="outline" className="self-start" disabled={leaving || !ACCOUNT_NAME.test(ownName)}>
            {t("creatorConnect.devSignIn")}
          </Button>
        </form>
      </Card>
      <Button variant="ghost" className="self-start" disabled={leaving} onClick={() => back({ error: "access_denied" })}>
        {t("creatorConnect.devCancel")}
      </Button>
    </PageContainer>
  );
}
