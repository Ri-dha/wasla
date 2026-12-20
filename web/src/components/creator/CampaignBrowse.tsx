"use client";

import Link from "next/link";
import { useState } from "react";
import { EmptyState } from "@/components/layout/EmptyState";
import { PageContainer } from "@/components/layout/PageContainer";
import { PageHeader } from "@/components/layout/PageHeader";
import { Pagination } from "@/components/shared/Pagination";
import { StatusBadge } from "@/components/shared/StatusBadge";
import { Button, buttonVariants } from "@/components/ui/button";
import { Card } from "@/components/ui/card";
import { useI18n } from "@/i18n/I18nProvider";
import { formatIqd } from "@/lib/money";
import { getDataSource, textOf, type BudgetBand, type CampaignBrowseQuery, type CampaignListing, type CampaignSort, type Platform } from "@/lib/data";
import { useData } from "@/lib/data/hooks";
import { routes } from "@/lib/routes";
import { AccountBanners } from "./AccountBanners";
import { Avatar, BudgetRange, ErrorNotice, LoadingBlocks, PLATFORMS, formatKey, platformKey, useFormat, useReference } from "./common";

const BANDS: BudgetBand[] = ["up_to_500k", "500k_to_1m", "over_1m"];
const SORTS: CampaignSort[] = ["closing_soon", "newest", "highest_budget"];

interface Filters {
  text: string;
  platform: Platform | "";
  nicheId: string;
  budget: BudgetBand | "";
  country: string;
  sort: CampaignSort;
  page: number;
}
const NO_FILTERS: Filters = { text: "", platform: "", nicheId: "", budget: "", country: "", sort: "closing_soon", page: 1 };

/** Open campaigns for a creator (/campaigns): search, filters, sort and pages. */
export function CampaignBrowse() {
  const { t, locale } = useI18n();
  const format = useFormat();
  const reference = useReference();
  const ds = getDataSource();
  const [filters, setFilters] = useState<Filters>(NO_FILTERS);
  const set = (change: Partial<Filters>) => setFilters((current) => ({ ...current, page: 1, ...change }));

  const query: CampaignBrowseQuery = {
    text: filters.text || undefined,
    platform: filters.platform || undefined,
    nicheId: filters.nicheId || undefined,
    budget: filters.budget || undefined,
    country: filters.country || undefined,
    sort: filters.sort,
    page: filters.page,
  };
  const key = JSON.stringify(query);
  const { data, loading, error } = useData(`browse:${key}`, () => ds.campaigns.browse(query), [key]);
  // Keep the last page of results on screen while the next one loads.
  const [shown, setShown] = useState(data);
  if (data && data !== shown) setShown(data);
  const page = data ?? shown;

  const filtered = filters.text !== "" || filters.platform !== "" || filters.nicheId !== "" || filters.budget !== "" || filters.country !== "";
  const bandLabel = (band: BudgetBand) =>
    band === "up_to_500k"
      ? t("creatorBrowse.bandUpTo", { amount: formatIqd(500_000, locale) })
      : band === "500k_to_1m"
        ? t("creatorBrowse.bandBetween", { from: formatIqd(500_000, locale), to: formatIqd(1_000_000, locale) })
        : t("creatorBrowse.bandOver", { amount: formatIqd(1_000_000, locale) });

  return (
    <PageContainer>
      <AccountBanners />
      <PageHeader title={t("nav.campaigns")} description={t("creatorBrowse.subtitle")} />

      <Card className="flex-row flex-wrap gap-3 p-4" role="search" aria-label={t("creatorBrowse.filters")}>
        <label className="input h-11 min-w-0 flex-[1_1_220px]">
          <svg aria-hidden="true" width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" className="flex-none opacity-60">
            <circle cx="11" cy="11" r="7" />
            <path d="m20 20-3.5-3.5" />
          </svg>
          <input
            type="search"
            className="min-w-0 grow"
            placeholder={t("creatorBrowse.search")}
            aria-label={t("creatorBrowse.search")}
            value={filters.text}
            onChange={(event) => set({ text: event.target.value })}
          />
        </label>
        <select className="select h-11 flex-[1_1_150px]" aria-label={t("creatorCommon.platform")} value={filters.platform} onChange={(event) => set({ platform: event.target.value as Platform | "" })}>
          <option value="">{t("creatorBrowse.anyPlatform")}</option>
          {PLATFORMS.map((platform) => (
            <option key={platform} value={platform}>
              {t(platformKey(platform))}
            </option>
          ))}
        </select>
        <select className="select h-11 flex-[1_1_150px]" aria-label={t("creatorBrowse.niche")} value={filters.nicheId} onChange={(event) => set({ nicheId: event.target.value })}>
          <option value="">{t("creatorBrowse.anyNiche")}</option>
          {(reference.lists?.niches ?? []).map((niche) => (
            <option key={niche.id} value={niche.id}>
              {reference.label("niches", niche.id)}
            </option>
          ))}
        </select>
        <select className="select h-11 flex-[1_1_170px]" aria-label={t("creatorBrowse.budget")} value={filters.budget} onChange={(event) => set({ budget: event.target.value as BudgetBand | "" })}>
          <option value="">{t("creatorBrowse.anyBudget")}</option>
          {BANDS.map((band) => (
            <option key={band} value={band}>
              {bandLabel(band)}
            </option>
          ))}
        </select>
        <select className="select h-11 flex-[1_1_130px]" aria-label={t("creatorBrowse.country")} value={filters.country} onChange={(event) => set({ country: event.target.value })}>
          <option value="">{t("creatorBrowse.anyCountry")}</option>
          {(reference.lists?.countries ?? [])
            .filter((country) => country.id !== "other")
            .map((country) => (
              <option key={country.id} value={country.id}>
                {reference.label("countries", country.id)}
              </option>
            ))}
        </select>
      </Card>

      <div className="flex flex-wrap items-center justify-between gap-3">
        <p role="status" className="text-base-content/70">
          {page ? (page.total === 1 ? t("creatorBrowse.countOne") : t("creatorBrowse.count", { count: format.number(page.total) })) : t("common.loading")}
          {loading && page && <span className="loading ms-2 loading-xs loading-spinner align-middle" />}
        </p>
        <label className="flex items-center gap-2 text-sm">
          {t("creatorBrowse.sortBy")}
          <select className="select h-11 w-auto select-sm" value={filters.sort} onChange={(event) => set({ sort: event.target.value as CampaignSort })}>
            {SORTS.map((sort) => (
              <option key={sort} value={sort}>
                {t(`creatorBrowse.sort_${sort}`)}
              </option>
            ))}
          </select>
        </label>
      </div>

      <ErrorNotice error={error} />
      {!page ? (
        !error && <LoadingBlocks />
      ) : page.items.length === 0 ? (
        <EmptyState
          title={t("creatorBrowse.emptyTitle")}
          description={filtered ? t("creatorBrowse.emptyFiltered") : t("creatorBrowse.emptyBody")}
          action={
            filtered && (
              <Button variant="outline" onClick={() => setFilters({ ...NO_FILTERS, sort: filters.sort })}>
                {t("creatorBrowse.clear")}
              </Button>
            )
          }
        />
      ) : (
        <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-3">
          {page.items.map((listing) => (
            <CampaignCard key={listing.campaign.id} listing={listing} />
          ))}
        </div>
      )}
      {page && <Pagination className="self-center" page={page.page} pageCount={page.pageCount} onPageChange={(next) => setFilters((current) => ({ ...current, page: next }))} />}
    </PageContainer>
  );
}

function CampaignCard({ listing }: { listing: CampaignListing }) {
  const { t, locale } = useI18n();
  const format = useFormat();
  const reference = useReference();
  const { campaign, brand, myApplication, closesInDays } = listing;
  const title = textOf(campaign, "title", locale);
  const brandName = textOf(brand, "name", locale);
  const separator = t("creatorCommon.listSeparator");
  const soon = closesInDays !== null && closesInDays <= 7;

  const state = myApplication?.state;
  const action =
    state === "invited" ? (
      <Link href={routes.campaign(locale, campaign.id)} className={buttonVariants()}>
        {t("creatorBrowse.viewAndReply")}
      </Link>
    ) : state === "applied" || state === "shortlisted" ? (
      <Link href={routes.applications(locale)} className={buttonVariants({ variant: "outline" })}>
        {t("creatorBrowse.viewApplication")}
      </Link>
    ) : state === "accepted" && myApplication?.dealId ? (
      <Link href={routes.deal(locale, myApplication.dealId)} className={buttonVariants({ variant: "outline" })}>
        {t("creatorCommon.openDeal")}
      </Link>
    ) : !myApplication && !listing.eligible ? (
      <button type="button" className="btn min-h-11 btn-disabled" disabled aria-describedby={`why-${campaign.id}`}>
        {t("creatorBrowse.needsFollowers", { count: format.number(campaign.followerMin) })}
      </button>
    ) : (
      <Link href={routes.campaign(locale, campaign.id)} className={buttonVariants({ variant: "outline" })}>
        {t("creatorBrowse.viewCampaign")}
      </Link>
    );

  return (
    <Card className="gap-3.5">
      <div className="flex items-start justify-between gap-3">
        <div className="flex min-w-0 items-center gap-3">
          <Avatar name={brandName} image={brand.logo} shape="brand" />
          <div className="min-w-0">
            <h2 className="font-semibold">
              <Link href={routes.campaign(locale, campaign.id)} className="link-hover link">
                {title}
              </Link>
            </h2>
            <p className="text-sm text-base-content/70">{[brandName, reference.label("cities", brand.cityId)].filter(Boolean).join(separator)}</p>
          </div>
        </div>
        {state && <StatusBadge kind="application" state={state} />}
      </div>
      <p dir="auto" className="text-base-content/70">{textOf(campaign, "summary", locale)}</p>
      <ul className="flex flex-wrap gap-1.5">
        {campaign.platforms.map((platform) => (
          <li key={platform} className="badge badge-ghost">
            {t(platformKey(platform))}
          </li>
        ))}
        <li className="badge badge-ghost">{campaign.deliverableTypes.map((type) => t(formatKey(type))).join(separator)}</li>
        {campaign.nicheIds.slice(0, 1).map((nicheId) => (
          <li key={nicheId} className="badge badge-ghost">
            {reference.label("niches", nicheId)}
          </li>
        ))}
        {campaign.followerMin > 0 && <li className="badge badge-ghost">{t("creatorBrowse.followersPlus", { count: format.number(campaign.followerMin) })}</li>}
      </ul>
      <div className="mt-auto flex flex-wrap items-center justify-between gap-x-3 gap-y-1">
        <BudgetRange min={campaign.budgetMin} max={campaign.budgetMax} className="font-semibold" />
        {closesInDays !== null && campaign.applicationDeadline && (
          <span className={soon ? "text-sm font-medium text-accent" : "text-sm text-base-content/70"}>
            {closesInDays === 0
              ? t("creatorBrowse.closesToday")
              : closesInDays === 1
                ? t("creatorBrowse.closesTomorrow")
                : soon
                  ? t("creatorBrowse.closesInDays", { count: format.number(closesInDays) })
                  : t("creatorCommon.closesOn", { date: format.day(campaign.applicationDeadline) })}
          </span>
        )}
      </div>
      {action}
      {!myApplication && !listing.eligible && (
        <p id={`why-${campaign.id}`} className="text-sm text-base-content/70">
          {t("creatorBrowse.needsFollowersWhy", { platforms: campaign.platforms.map((platform) => t(platformKey(platform))).join(separator) })}{" "}
          <Link href={routes.campaign(locale, campaign.id)} className="link">
            {t("creatorBrowse.viewCampaign")}
          </Link>
        </p>
      )}
    </Card>
  );
}
