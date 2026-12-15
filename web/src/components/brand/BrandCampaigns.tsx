"use client";

import Link from "next/link";
import { useState } from "react";
import { EmptyState } from "@/components/layout/EmptyState";
import { PageContainer } from "@/components/layout/PageContainer";
import { PageHeader } from "@/components/layout/PageHeader";
import { DataTable, type Column } from "@/components/shared/DataTable";
import { StatusBadge } from "@/components/shared/StatusBadge";
import { useI18n, type I18nKey } from "@/i18n/I18nProvider";
import { getDataSource, textOf, type BrandCampaignRow, type CampaignState } from "@/lib/data";
import { useData } from "@/lib/data/hooks";
import { routes } from "@/lib/routes";
import { cn } from "@/lib/utils";
import { PlusIcon } from "./icons";
import { ErrorAlert, LoadingBlocks, platformKey, useFormat } from "./shared";

type Tab = "all" | CampaignState;
const TABS: { id: Tab; label: I18nKey }[] = [
  { id: "all", label: "brandCampaigns.tabAll" },
  { id: "draft", label: "brandCampaigns.tabDraft" },
  { id: "open", label: "brandCampaigns.tabOpen" },
  { id: "closed", label: "brandCampaigns.tabClosed" },
  { id: "completed", label: "brandCampaigns.tabCompleted" },
];

/** The brand's campaigns (/campaigns for a brand). */
export function BrandCampaigns() {
  const { t, locale } = useI18n();
  const format = useFormat();
  const [tab, setTab] = useState<Tab>("all");
  const ds = getDataSource();
  const brand = useData("brand:profile-name", () => ds.profiles.getBrand());
  const { data, loading, error, reload } = useData("brand:campaigns", () => ds.campaigns.listMine(tab === "all" ? undefined : tab), [tab]);
  const counts = data?.countsByState;

  const newCampaign = (
    <Link href={routes.campaignNew(locale)} className="btn btn-primary min-h-11">
      <PlusIcon />
      {t("brandCommon.newCampaign")}
    </Link>
  );

  const notSet = <span className="text-base-content/70">{t("brandCommon.notSet")}</span>;
  const columns: Column<BrandCampaignRow>[] = [
    {
      id: "campaign",
      header: t("brandCampaigns.colCampaign"),
      rowHeader: true,
      className: "min-w-56",
      cell: ({ campaign }) => (
        <Link
          href={campaign.state === "draft" ? routes.campaignEdit(locale, campaign.id) : routes.campaign(locale, campaign.id)}
          className="link inline-flex min-h-9 items-center font-semibold link-hover"
        >
          {textOf(campaign, "title", locale)}
        </Link>
      ),
    },
    { id: "state", header: t("brandCampaigns.colState"), cell: ({ campaign }) => <StatusBadge kind="campaign" state={campaign.state} /> },
    {
      id: "platforms",
      header: t("brandCampaigns.colPlatforms"),
      className: "min-w-36",
      cell: ({ campaign }) => (campaign.platforms.length ? format.commas(campaign.platforms.map((p) => t(platformKey[p]))) : notSet),
    },
    {
      id: "budget",
      header: t("brandCampaigns.colBudget"),
      numeric: true,
      cell: ({ campaign }) =>
        campaign.budgetMin !== null && campaign.budgetMax !== null ? <bdi>{format.moneyRange(campaign.budgetMin, campaign.budgetMax)}</bdi> : notSet,
    },
    { id: "applicants", header: t("brandCampaigns.colApplicants"), numeric: true, cell: ({ counts: c }) => format.number(c.applicants) },
    { id: "deals", header: t("brandCampaigns.colDeals"), numeric: true, cell: ({ counts: c }) => format.number(c.deals) },
    {
      id: "closes",
      header: t("brandCampaigns.colCloses"),
      className: "whitespace-nowrap",
      cell: ({ campaign }) => (campaign.applicationDeadline ? format.day(campaign.applicationDeadline) : notSet),
    },
  ];

  const brandName = brand.data ? textOf(brand.data, "name", locale) : "";

  return (
    <PageContainer>
      <PageHeader
        title={t("pages.brandCampaigns")}
        description={brandName ? t("brandCampaigns.subtitle", { brand: brandName }) : t("brandCampaigns.subtitlePlain")}
        actions={newCampaign}
      />
      <div className="overflow-x-auto">
        <div role="tablist" aria-label={t("brandCampaigns.tabsLabel")} className="tabs-border tabs flex-nowrap">
          {TABS.map(({ id, label }) => (
            <button
              key={id}
              type="button"
              role="tab"
              aria-selected={tab === id}
              className={cn("tab min-h-11 flex-nowrap whitespace-nowrap", tab === id && "tab-active")}
              onClick={() => setTab(id)}
            >
              {t(label)}
              {counts && <span className="ms-1">({format.number(counts[id])})</span>}
            </button>
          ))}
        </div>
      </div>
      <ErrorAlert error={error} onRetry={reload} />
      {!data && loading && <LoadingBlocks rows={2} />}
      {data && (
        <DataTable
          columns={columns}
          rows={data.rows}
          rowKey={(row) => row.campaign.id}
          caption={t("pages.brandCampaigns")}
          empty={
            <EmptyState
              title={tab === "all" ? t("brandCampaigns.emptyAllTitle") : t("brandCampaigns.emptyTabTitle")}
              description={tab === "all" ? t("brandCampaigns.emptyAllBody") : t("brandCampaigns.emptyTabBody")}
              action={tab === "all" || tab === "draft" ? newCampaign : undefined}
            />
          }
        />
      )}
      <p className="text-sm text-base-content/70">{t("brandCampaigns.footnote")}</p>
    </PageContainer>
  );
}
