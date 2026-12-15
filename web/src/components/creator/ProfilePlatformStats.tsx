"use client";

import { StatRow } from "@/components/layout/StatRow";
import { ClockIcon, WarningIcon } from "@/components/shared/icons";
import { Card } from "@/components/ui/card";
import { useI18n, type I18nKey } from "@/i18n/I18nProvider";
import type { AudienceSlice, SocialAccountView } from "@/lib/data";
import { DotList, platformKey, useFormat, useReference } from "./common";

const AGE_KEYS: Record<string, I18nKey> = {
  "18-24": "creatorProfile.age_18_24",
  "25-34": "creatorProfile.age_25_34",
  "35-44": "creatorProfile.age_35_44",
  "45+": "creatorProfile.age_45_plus",
};

/** One connected platform on a public profile: when it was read, the numbers, and who watches. */
export function PlatformStats({ account }: { account: SocialAccountView }) {
  const { t } = useI18n();
  const format = useFormat();
  const reference = useReference();
  const stats = account.latest;
  const platform = t(platformKey(account.platform));
  if (!stats) return null;

  const when = account.lastSyncedAt ?? stats.takenAt;
  const updated =
    account.ageDays === 0
      ? t("creatorProfile.updatedTodayAt", { platform, time: format.time(when) })
      : t("creatorProfile.updatedOn", { platform, date: format.longDay(when), time: format.time(when) });
  const noAudience = !stats.audienceByCountry && !stats.audienceByAge;

  return (
    <section className="flex flex-col gap-4">
      <div className="flex flex-wrap items-center justify-between gap-x-6 gap-y-1">
        <h2 className="text-xl font-semibold">
          <DotList items={[platform, <bdi key="handle" dir="ltr">{account.handle}</bdi>]} />
        </h2>
        <span className="inline-flex items-center gap-1.5 text-sm text-base-content/70">
          <ClockIcon width={16} height={16} className="flex-none" />
          {updated}
        </span>
      </div>

      {account.stale && (
        <div role="alert" className="alert alert-soft text-base-content alert-warning">
          <WarningIcon className="flex-none" />
          <span>
            <strong>{t("creatorProfile.staleTitle", { days: format.number(account.ageDays ?? 0) })}</strong> {t("creatorProfile.staleBody", { platform })}
          </span>
        </div>
      )}

      <StatRow
        stats={[
          { label: account.platform === "youtube" ? t("creatorProfile.subscribers") : t("creatorProfile.followers"), value: format.number(stats.followers) },
          { label: t("creatorProfile.engagement"), value: format.percent(stats.engagementRate), hint: t("creatorProfile.engagementHint") },
          { label: t("creatorProfile.avgViews"), value: format.number(stats.avgViews) },
          { label: t("creatorProfile.avgLikes"), value: format.number(stats.avgLikes) },
          { label: t("creatorProfile.avgComments"), value: format.number(stats.avgComments) },
        ]}
      />

      {noAudience ? (
        <p className="text-sm text-base-content/70">{t("creatorProfile.noAudience", { platform })}</p>
      ) : (
        <div className="grid gap-4 md:grid-cols-2">
          {stats.audienceByCountry && (
            <AudienceCard
              title={t("creatorProfile.byCountry")}
              slices={stats.audienceByCountry}
              labelOf={(label) => reference.label("countries", label)}
              tone="progress-primary"
            />
          )}
          {stats.audienceByAge && (
            <AudienceCard
              title={t("creatorProfile.byAge")}
              slices={stats.audienceByAge}
              labelOf={(label) => (AGE_KEYS[label] ? t(AGE_KEYS[label]) : label)}
              tone="progress-secondary"
            />
          )}
        </div>
      )}
    </section>
  );
}

function AudienceCard({ title, slices, labelOf, tone }: { title: string; slices: AudienceSlice[]; labelOf: (label: string) => string; tone: string }) {
  const format = useFormat();
  return (
    <Card className="gap-3.5">
      <h3 className="font-semibold">{title}</h3>
      <ul className="flex flex-col gap-2.5">
        {slices.map((slice) => {
          const label = labelOf(slice.label);
          return (
            <li key={slice.label}>
              <div className="flex items-center justify-between gap-3 text-sm">
                <span>{label}</span>
                <span className="tabular-nums">{format.percent(slice.percent)}</span>
              </div>
              <progress className={`progress ${tone}`} value={slice.percent} max={100} aria-label={label} />
            </li>
          );
        })}
      </ul>
    </Card>
  );
}
