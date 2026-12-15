"use client";

import Link from "next/link";
import { EmptyState } from "@/components/layout/EmptyState";
import { PageContainer } from "@/components/layout/PageContainer";
import { PageHeader } from "@/components/layout/PageHeader";
import { SplitLayout } from "@/components/layout/SplitLayout";
import { StatRow } from "@/components/layout/StatRow";
import { CheckIcon, WarningIcon } from "@/components/shared/icons";
import { Money } from "@/components/shared/Money";
import { buttonVariants } from "@/components/ui/button";
import { Card } from "@/components/ui/card";
import { useI18n } from "@/i18n/I18nProvider";
import { formatIqd } from "@/lib/money";
import { getDataSource, textOf, type CampaignListing, type CreatorDashboard as CreatorDashboardData } from "@/lib/data";
import { useData } from "@/lib/data/hooks";
import { routes } from "@/lib/routes";
import { AccountBanners } from "./AccountBanners";
import { AttentionList } from "./DashboardAttention";
import { Avatar, BudgetRange, DotList, ErrorNotice, LoadingBlocks, PLATFORMS, formatKey, platformKey, useFormat, useReference } from "./common";

/** The creator's dashboard (/dashboard). */
export function CreatorDashboard() {
  const { t, locale } = useI18n();
  const format = useFormat();
  const ds = getDataSource();
  const { data, loading, error } = useData("creator-dashboard", () => ds.dashboards.creator(), []);

  if (!data) {
    return (
      <PageContainer>
        <AccountBanners />
        <PageHeader title={t("pages.creatorDashboard")} />
        {loading ? <LoadingBlocks /> : <ErrorNotice error={error} />}
      </PageContainer>
    );
  }

  const { profile, stats, attention } = data;
  const firstName = textOf(profile.profile, "personName", locale).trim().split(/\s+/)[0] || textOf(profile.profile, "displayName", locale);
  const count = attention.length;
  const needs =
    count === 0 ? t("creatorDashboard.needsNone") : count === 1 ? t("creatorDashboard.needsOne") : t("creatorDashboard.needsMany", { count: format.number(count) });

  return (
    <PageContainer>
      <AccountBanners />
      <PageHeader
        title={t("creatorDashboard.welcome", { name: firstName })}
        description={<DotList items={[textOf(profile.profile, "displayName", locale), needs]} />}
        actions={
          <Link href={routes.campaigns(locale)} className={buttonVariants()}>
            {t("creatorDashboard.browse")}
          </Link>
        }
      />

      {data.staleAccounts.map((account) => (
        <div key={account.id} role="alert" className="alert alert-soft text-base-content alert-warning">
          <WarningIcon className="flex-none" />
          <span>
            <strong>{t("creatorDashboard.staleTitle", { platform: t(platformKey(account.platform)), days: format.number(account.ageDays ?? 0) })}</strong>{" "}
            {t("creatorDashboard.staleBody", { platform: t(platformKey(account.platform)) })}
          </span>
          <Link href={`${routes.profile(locale)}#platforms`} className="btn btn-sm min-h-11">
            {t("creatorCommon.reconnect")}
          </Link>
        </div>
      ))}

      <StatRow
        stats={[
          {
            label: t("creatorDashboard.statWaiting"),
            value: format.number(stats.applicationsWaiting),
            hint: t("creatorDashboard.statShortlisted", { count: format.number(stats.shortlisted) }),
          },
          {
            label: t("creatorDashboard.statInvitations"),
            value: format.number(stats.invitations),
            hint: stats.invitationFromBrand ? t("creatorDashboard.statInvitationFrom", { brand: textOf(stats.invitationFromBrand, "text", locale) }) : t("creatorDashboard.statNoInvitations"),
          },
          {
            label: t("creatorDashboard.statDeals"),
            value: format.number(stats.activeDeals),
            hint: t("creatorDashboard.statDueThisWeek", { count: format.number(stats.deliverablesDueThisWeek) }),
          },
          {
            label: t("creatorDashboard.statOwed"),
            value: <Money amount={stats.owedToYou} />,
            hint:
              stats.markedPaidToConfirm > 0
                ? t("creatorDashboard.statMarkedPaid", { amount: formatIqd(stats.markedPaidToConfirm, locale) })
                : t("creatorDashboard.statNothingToConfirm"),
            tone: stats.markedPaidToConfirm > 0 ? "warning" : "default",
          },
        ]}
      />

      <SplitLayout side={<ProfileSide data={data} />}>
        <h2 className="text-xl font-semibold">{t("creatorDashboard.attentionTitle")}</h2>
        {attention.length === 0 ? (
          <EmptyState icon={<CheckIcon />} title={t("creatorDashboard.attentionEmptyTitle")} description={t("creatorDashboard.attentionEmptyBody")} />
        ) : (
          <AttentionList items={attention} />
        )}

        <h2 className="mt-2 text-xl font-semibold">{t("creatorDashboard.suggestedTitle")}</h2>
        {data.suggestedCampaigns.length === 0 ? (
          <EmptyState
            title={t("creatorDashboard.suggestedEmptyTitle")}
            description={t("creatorDashboard.suggestedEmptyBody")}
            action={
              <Link href={routes.campaigns(locale)} className={buttonVariants({ variant: "outline" })}>
                {t("creatorDashboard.browse")}
              </Link>
            }
          />
        ) : (
          <div className="grid gap-4 sm:grid-cols-2">
            {data.suggestedCampaigns.map((listing) => (
              <SuggestedCard key={listing.campaign.id} listing={listing} myNicheIds={profile.profile.nicheIds} />
            ))}
          </div>
        )}
      </SplitLayout>
    </PageContainer>
  );
}

function SuggestedCard({ listing, myNicheIds }: { listing: CampaignListing; myNicheIds: string[] }) {
  const { t, locale } = useI18n();
  const format = useFormat();
  const reference = useReference();
  const { campaign, brand } = listing;
  const niche = campaign.nicheIds.find((id) => myNicheIds.includes(id)) ?? campaign.nicheIds[0];
  return (
    <Card className="gap-3">
      <div className="flex items-start justify-between gap-3">
        <h3 className="font-semibold">{textOf(campaign, "title", locale)}</h3>
        {niche && <span className="badge badge-ghost whitespace-nowrap">{reference.label("niches", niche)}</span>}
      </div>
      <p className="text-sm text-base-content/70">
        <DotList
          items={[
            textOf(brand, "name", locale),
            `${campaign.platforms.map((p) => t(platformKey(p))).join(t("creatorCommon.listSeparator"))} ${campaign.deliverableTypes.map((f) => t(formatKey(f))).join(t("creatorCommon.listSeparator"))}`,
            campaign.applicationDeadline && t("creatorCommon.closesOn", { date: format.day(campaign.applicationDeadline) }),
          ]}
        />
      </p>
      <div className="mt-auto flex flex-wrap items-center justify-between gap-3">
        <BudgetRange min={campaign.budgetMin} max={campaign.budgetMax} className="font-semibold" />
        <Link href={routes.campaign(locale, campaign.id)} className={buttonVariants({ variant: "outline", size: "sm" })}>
          {t("creatorCommon.view")}
          <span className="sr-only">{textOf(campaign, "title", locale)}</span>
        </Link>
      </div>
    </Card>
  );
}

function ProfileSide({ data }: { data: CreatorDashboardData }) {
  const { t, locale } = useI18n();
  const format = useFormat();
  const reference = useReference();
  const { profile, accounts, completeness } = data.profile;
  const name = textOf(profile, "displayName", locale);
  const missing = completeness.missing[0];
  const hint =
    missing === undefined
      ? t("creatorDashboard.completeDone")
      : missing === "rate_for_every_account" && completeness.platformsWithoutRate[0]
        ? t("creatorDashboard.missing_rate_for_every_account", { platform: t(platformKey(completeness.platformsWithoutRate[0])) })
        : t(`creatorDashboard.missing_${missing}`, { platform: "" });

  return (
    <>
      <h2 className="text-xl font-semibold">{t("creatorDashboard.profileTitle")}</h2>
      <Card className="gap-3">
        <div className="flex items-center gap-3">
          <Avatar name={name} image={profile.photo} />
          <div className="min-w-0">
            <div className="font-semibold">{name}</div>
            <div className="text-sm text-base-content/70">
              <DotList items={[profile.nicheIds[0] && reference.label("niches", profile.nicheIds[0]), reference.label("cities", profile.cityId)]} />
            </div>
          </div>
        </div>
        <progress className="progress progress-primary" value={completeness.percent} max={100} aria-label={t("creatorDashboard.completeness")} />
        <p className="text-sm text-base-content/70">
          {t("creatorDashboard.completePercent", { percent: format.number(completeness.percent) })} {hint}
        </p>
        <div className="flex flex-wrap gap-2">
          {profile.publicProfileEnabled && (
            <Link href={routes.creator(locale, profile.publicHandle)} className={buttonVariants({ variant: "outline", size: "sm" })}>
              {t("creatorCommon.viewPublicProfile")}
            </Link>
          )}
          <Link href={routes.profile(locale)} className={buttonVariants({ variant: "ghost", size: "sm" })}>
            {t("creatorCommon.edit")}
          </Link>
        </div>
      </Card>

      <Card className="gap-1">
        <h3 className="mb-1 font-semibold">{t("creatorDashboard.platformsTitle")}</h3>
        {PLATFORMS.map((platform) => {
          const account = accounts.find((a) => a.platform === platform);
          const connected = account?.status === "connected";
          return (
            <div key={platform} className="flex min-h-11 flex-wrap items-center justify-between gap-2">
              <span>{t(platformKey(platform))}</span>
              {account && connected ? (
                <span className="inline-flex items-center gap-1.5 text-sm">
                  <span aria-hidden="true" className={account.stale ? "status status-warning" : "status status-success"} />
                  {account.stale
                    ? t("creatorCommon.daysOld", { days: format.number(account.ageDays ?? 0) })
                    : account.ageDays === 0
                      ? t("creatorCommon.updatedToday")
                      : t("creatorCommon.updatedDaysAgo", { days: format.number(account.ageDays ?? 0) })}
                </span>
              ) : (
                <Link href={`${routes.profile(locale)}#platforms`} className="link inline-flex min-h-11 items-center text-sm link-primary">
                  {account ? t("creatorCommon.reconnect") : t("creatorCommon.connect")}
                  <span className="sr-only">{t(platformKey(platform))}</span>
                </Link>
              )}
            </div>
          );
        })}
      </Card>
    </>
  );
}
