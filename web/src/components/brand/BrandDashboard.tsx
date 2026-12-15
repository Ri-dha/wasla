"use client";

import Link from "next/link";
import { EmptyState } from "@/components/layout/EmptyState";
import { PageContainer } from "@/components/layout/PageContainer";
import { PageHeader } from "@/components/layout/PageHeader";
import { SplitLayout } from "@/components/layout/SplitLayout";
import { StatRow } from "@/components/layout/StatRow";
import { CheckIcon } from "@/components/shared/icons";
import { Money } from "@/components/shared/Money";
import { StatusBadge } from "@/components/shared/StatusBadge";
import { Card } from "@/components/ui/card";
import { useI18n } from "@/i18n/I18nProvider";
import { getDataSource, textOf, type AttentionItem, type BrandCampaignRow } from "@/lib/data";
import { useData } from "@/lib/data/hooks";
import { routes } from "@/lib/routes";
import { AccountBanners } from "./AccountBanners";
import { AttentionList } from "./AttentionList";
import { PlusIcon } from "./icons";
import { daysBetween, ErrorAlert, LoadingBlocks, today, useFormat } from "./shared";

/** The brand's dashboard (/dashboard). */
export function BrandDashboard() {
  const { t, locale } = useI18n();
  const format = useFormat();
  const { data, loading, error, reload } = useData("brand:dashboard", () => getDataSource().dashboards.brand());

  const newCampaign = (
    <Link href={routes.campaignNew(locale)} className="btn btn-primary min-h-11">
      <PlusIcon />
      {t("brandCommon.newCampaign")}
    </Link>
  );

  if (!data) {
    return (
      <PageContainer>
        <AccountBanners />
        <PageHeader title={t("pages.brandDashboard")} actions={newCampaign} />
        {loading ? <LoadingBlocks /> : <ErrorAlert error={error} onRetry={reload} />}
      </PageContainer>
    );
  }

  const { brand, stats, attention, campaigns } = data;
  const brandName = textOf(brand, "name", locale);
  const count = attention.length;
  const needs =
    count === 0 ? t("brandDashboard.nothingNeedsYou") : count === 1 ? t("brandDashboard.oneThingNeedsYou") : t("brandDashboard.thingsNeedYou", { count: format.number(count) });
  const titleOf = (item: AttentionItem) => {
    const row = campaigns.find((r) => r.campaign.id === item.campaignId);
    return row ? textOf(row.campaign, "title", locale) : (item.campaignTitle ?? "");
  };

  return (
    <PageContainer>
      <AccountBanners />
      <PageHeader
        title={t("brandDashboard.welcome", { name: brand.contactName || brandName })}
        description={
          <>
            <bdi>{brandName}</bdi> · {needs}
          </>
        }
        actions={newCampaign}
      />
      <ErrorAlert error={error} onRetry={reload} />
      <StatRow
        stats={[
          {
            label: t("brandDashboard.statOpen"),
            value: format.number(stats.openCampaigns),
            hint:
              stats.campaignsClosingThisWeek > 0
                ? t(stats.campaignsClosingThisWeek === 1 ? "brandDashboard.statClosesOne" : "brandDashboard.statCloses", {
                    count: format.number(stats.campaignsClosingThisWeek),
                  })
                : t("brandDashboard.statClosesNone"),
          },
          { label: t("brandDashboard.statApplicants"), value: format.number(stats.newApplicants), hint: t("brandDashboard.statApplicantsHint") },
          {
            label: t("brandDashboard.statDeals"),
            value: format.number(stats.activeDeals),
            hint:
              stats.dealsWaitingForReview > 0
                ? t("brandDashboard.statDealsReview", { count: format.number(stats.dealsWaitingForReview) })
                : t("brandDashboard.statDealsNone"),
          },
          {
            label: t("brandDashboard.statOwed"),
            value: <Money amount={stats.owed} className="text-2xl" />,
            hint: stats.overdue > 0 ? t("brandDashboard.statOverdue", { amount: format.money(stats.overdue) }) : t("brandDashboard.statOverdueNone"),
            tone: stats.overdue > 0 ? "error" : "default",
          },
        ]}
      />
      <SplitLayout
        side={
          <>
            <h2 className="text-xl font-semibold">{t("brandDashboard.yourCampaigns")}</h2>
            {campaigns.length === 0 ? (
              <EmptyState title={t("brandDashboard.noCampaignsTitle")} description={t("brandDashboard.noCampaignsBody")} className="py-8" />
            ) : (
              campaigns.map((row) => <CampaignCard key={row.campaign.id} row={row} />)
            )}
            <Link href={routes.campaigns(locale)} className="link inline-flex min-h-11 items-center self-start font-semibold link-primary link-hover">
              {t("brandDashboard.allCampaigns")}
            </Link>
          </>
        }
      >
        <h2 className="text-xl font-semibold">{t("brandDashboard.attention")}</h2>
        {attention.length === 0 ? (
          <EmptyState icon={<CheckIcon />} title={t("brandDashboard.attentionEmptyTitle")} description={t("brandDashboard.attentionEmptyBody")} />
        ) : (
          <AttentionList items={attention} titleOf={titleOf} />
        )}
      </SplitLayout>
    </PageContainer>
  );
}

function CampaignCard({ row }: { row: BrandCampaignRow }) {
  const { t, locale } = useI18n();
  const format = useFormat();
  const { campaign, counts } = row;
  const open = campaign.state === "open";
  const parts: string[] = [];
  if (open) {
    parts.push(t("brandDashboard.cardApplicants", { count: format.number(counts.applicants) }));
    if (campaign.applicationDeadline) parts.push(t("brandDashboard.cardCloses", { date: format.day(campaign.applicationDeadline) }));
  } else if (counts.dealsInProgress > 0) {
    parts.push(t("brandDashboard.cardDealsInProgress", { count: format.number(counts.dealsInProgress) }));
  } else {
    parts.push(t("brandDashboard.cardDeals", { count: format.number(counts.deals) }));
  }
  // How much of the application window (published to deadline) has gone by.
  let used: number | null = null;
  if (open && campaign.publishedAt && campaign.applicationDeadline) {
    const whole = Math.max(daysBetween(campaign.publishedAt, campaign.applicationDeadline), 1);
    used = Math.min(Math.max(Math.round((daysBetween(campaign.publishedAt, today()) / whole) * 100), 0), 100);
  }
  return (
    <Card className="gap-2 p-4">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <h3 className="min-w-0 font-semibold">
          <Link href={routes.campaign(locale, campaign.id)} className="link link-hover">
            {textOf(campaign, "title", locale)}
          </Link>
        </h3>
        <StatusBadge kind="campaign" state={campaign.state} />
      </div>
      <p className="text-sm text-base-content/70">{parts.join(" · ")}</p>
      {used !== null && <progress className="progress progress-primary" value={used} max={100} aria-label={t("brandDashboard.windowUsed")} />}
    </Card>
  );
}
