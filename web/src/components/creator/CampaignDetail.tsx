"use client";

import Link from "next/link";
import type { ReactNode } from "react";
import { EmptyState } from "@/components/layout/EmptyState";
import { PageContainer } from "@/components/layout/PageContainer";
import { PageHeader } from "@/components/layout/PageHeader";
import { SplitLayout } from "@/components/layout/SplitLayout";
import { StatusBadge } from "@/components/shared/StatusBadge";
import { buttonVariants } from "@/components/ui/button";
import { Card } from "@/components/ui/card";
import { useI18n } from "@/i18n/I18nProvider";
import { getDataSource, textOf, type CampaignDetail as CampaignDetailData } from "@/lib/data";
import { useData } from "@/lib/data/hooks";
import { routes } from "@/lib/routes";
import { AccountBanners } from "./AccountBanners";
import { CampaignApplyPanel } from "./CampaignApplyPanel";
import { Avatar, BudgetRange, DotList, LoadingBlocks, formatKey, platformKey, useFormat, useReference } from "./common";

/** One campaign as a creator sees it (/campaigns/[id]): the brief, the facts, and the apply panel. */
export function CampaignDetail({ campaignId }: { campaignId: string }) {
  const { t, tError, locale } = useI18n();
  const ds = getDataSource();
  const { data, loading, error, reload } = useData(`campaign:${campaignId}`, () => ds.campaigns.get(campaignId), [campaignId]);
  const crumbs = [{ label: t("nav.campaigns"), href: routes.campaigns(locale) }];

  if (!data) {
    const missing = error?.code === "not_found" || error?.code === "campaign_not_found";
    return (
      <PageContainer>
        <PageHeader title={t("pages.campaignDetail")} breadcrumbs={[...crumbs, { label: t("pages.campaignDetail") }]} />
        {loading ? (
          <LoadingBlocks />
        ) : (
          <EmptyState
            title={missing ? t("creatorCampaign.notFoundTitle") : tError(error?.code)}
            description={missing ? t("creatorCampaign.notFoundBody") : undefined}
            action={
              <Link href={routes.campaigns(locale)} className={buttonVariants({ variant: "outline" })}>
                {t("creatorCampaign.browseOthers")}
              </Link>
            }
          />
        )}
      </PageContainer>
    );
  }

  const title = textOf(data.campaign, "title", locale);
  return (
    <PageContainer>
      <AccountBanners />
      <nav aria-label={t("common.breadcrumb")} className="breadcrumbs py-0 text-sm">
        <ul>
          <li>
            <Link href={routes.campaigns(locale)} className="inline-flex min-h-11 items-center text-primary">
              {t("nav.campaigns")}
            </Link>
          </li>
          <li>
            <span aria-current="page" className="text-base-content/70">
              {title}
            </span>
          </li>
        </ul>
      </nav>
      <SplitLayout wideSide side={<CampaignApplyPanel detail={data} reload={reload} />}>
        <Brief detail={data} />
      </SplitLayout>
    </PageContainer>
  );
}

function Brief({ detail }: { detail: CampaignDetailData }) {
  const { t, locale } = useI18n();
  const format = useFormat();
  const reference = useReference();
  const { campaign, brand } = detail;
  const brandName = textOf(brand, "name", locale);
  const separator = t("creatorCommon.listSeparator");
  const site = brand.website.trim();
  const siteHref = site && (/^https?:\/\//.test(site) ? site : `https://${site}`);

  return (
    <>
      <Card className="gap-4 p-5 sm:p-7">
        <div className="flex items-start gap-4">
          <Avatar name={brandName} image={brand.logo} shape="brand" className="size-16 text-xl" />
          <div className="min-w-0">
            <h1 className="text-2xl leading-tight font-bold tracking-tight sm:text-3xl rtl:tracking-normal">{textOf(campaign, "title", locale)}</h1>
            <p className="text-base-content/70">
              <DotList
                items={[
                  brandName,
                  reference.label("industries", brand.industryId),
                  [reference.label("cities", brand.cityId), reference.label("countries", brand.country)].filter(Boolean).join(separator),
                  siteHref && (
                    <a href={siteHref} target="_blank" rel="noreferrer" className="link" dir="ltr">
                      {site.replace(/^https?:\/\//, "")}
                    </a>
                  ),
                ]}
              />
            </p>
          </div>
        </div>
        <ul className="flex flex-wrap gap-1.5">
          <li className="flex">
            <StatusBadge kind="campaign" state={campaign.state} />
          </li>
          {campaign.platforms.map((platform) => (
            <li key={platform} className="badge badge-ghost">
              {t(platformKey(platform))}
            </li>
          ))}
          {campaign.deliverableTypes.map((type) => (
            <li key={type} className="badge badge-ghost">
              {t(formatKey(type))}
            </li>
          ))}
          {campaign.nicheIds.map((nicheId) => (
            <li key={nicheId} className="badge badge-ghost">
              {reference.label("niches", nicheId)}
            </li>
          ))}
        </ul>
        <h2 className="text-xl font-semibold">{t("creatorCampaign.briefTitle")}</h2>
        <p dir="auto" className="whitespace-pre-line">
          {textOf(campaign, "brief", locale)}
        </p>
        {campaign.requirements.length > 0 && (
          <>
            <h2 className="text-xl font-semibold">{t("creatorCampaign.deliverTitle")}</h2>
            <ul className="flex list-disc flex-col gap-1.5 ps-5">
              {campaign.requirements.map((line, i) => (
                <li key={i} dir="auto">
                  {line}
                </li>
              ))}
            </ul>
          </>
        )}
      </Card>

      <Card>
        <dl className="grid grid-cols-[repeat(auto-fit,minmax(170px,1fr))] gap-4">
          <Fact label={t("creatorCampaign.factBudget")}>
            <BudgetRange min={campaign.budgetMin} max={campaign.budgetMax} />
          </Fact>
          <Fact label={t("creatorCampaign.factCloses")}>
            {campaign.applicationDeadline ? format.longDay(campaign.applicationDeadline) : t("creatorCampaign.factNone")}
            {detail.closesInDays !== null && detail.closesInDays >= 0 && detail.closesInDays <= 7 && campaign.state === "open" && (
              <span className="block text-sm font-medium text-accent">
                {detail.closesInDays === 0
                  ? t("creatorBrowse.closesToday")
                  : detail.closesInDays === 1
                    ? t("creatorBrowse.closesTomorrow")
                    : t("creatorBrowse.closesInDays", { count: format.number(detail.closesInDays) })}
              </span>
            )}
          </Fact>
          <Fact label={t("creatorCampaign.factDue")}>{campaign.contentDueDate ? format.longDay(campaign.contentDueDate) : t("creatorCampaign.factNone")}</Fact>
          <Fact label={t("creatorCampaign.factFollowers")}>
            {campaign.followerMin > 0 ? <span className="tabular-nums">{format.number(campaign.followerMin)}</span> : t("creatorCampaign.factNoMinimum")}
          </Fact>
        </dl>
      </Card>
    </>
  );
}

function Fact({ label, children }: { label: string; children: ReactNode }) {
  return (
    <div>
      <dt className="text-sm text-base-content/70">{label}</dt>
      <dd className="text-[17px] font-semibold">{children}</dd>
    </div>
  );
}
