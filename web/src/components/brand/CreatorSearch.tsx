"use client";

import { useRef, useState } from "react";
import { EmptyState } from "@/components/layout/EmptyState";
import { PageContainer } from "@/components/layout/PageContainer";
import { PageHeader } from "@/components/layout/PageHeader";
import { SplitLayout } from "@/components/layout/SplitLayout";
import { Pagination } from "@/components/shared/Pagination";
import { Button } from "@/components/ui/button";
import { useI18n, type I18nKey } from "@/i18n/I18nProvider";
import { useAuth } from "@/lib/auth/AuthProvider";
import { getDataSource, textOf, type CreatorCard, type CreatorSort } from "@/lib/data";
import { useAction, useData } from "@/lib/data/hooks";
import { useCreatorStats } from "@/lib/data/platforms";
import { CreatorResultCard } from "./CreatorResultCard";
import { InviteToCampaignDialog } from "./InviteToCampaignDialog";
import { NO_FILTERS, SearchFilters, type Filters } from "./SearchFilters";
import { amountOf, ErrorAlert, LoadingBlocks, useFormat, useReference } from "./shared";

const PAGE_SIZE = 6;
const SORTS: { id: CreatorSort; label: I18nKey }[] = [
  { id: "engagement", label: "brandSearch.sortEngagement" },
  { id: "followers", label: "brandSearch.sortFollowers" },
  { id: "newest", label: "brandSearch.sortNewest" },
];

/** Creator search for a brand, and for an admin without the invite and save actions (/creators). */
export function CreatorSearch() {
  const { t, locale } = useI18n();
  const format = useFormat();
  const { user } = useAuth();
  const ds = getDataSource();
  const reference = useReference();
  const isBrand = user?.role === "BRAND";

  const [filters, setFilters] = useState<Filters>(NO_FILTERS);
  // Follower and engagement numbers exist only when a platform can be connected.
  const stats = useCreatorStats();
  const hasCreatorStats = stats.on;
  const [pickedSort, setSort] = useState<CreatorSort | null>(null);
  const sort = pickedSort ?? (hasCreatorStats ? "engagement" : "newest");
  const [page, setPage] = useState(1);
  const [view, setView] = useState<"search" | "saved">("search");
  const [inviting, setInviting] = useState<string | null>(null);
  const [dialogOpen, setDialogOpen] = useState(false);
  const [savingId, setSavingId] = useState<string | null>(null);
  const resultsRef = useRef<HTMLElement>(null);

  const search = useData(
    stats.ready ? "brand:search" : null,
    () =>
      ds.creators.search({
        platform: filters.platform || undefined,
        followersMin: amountOf(filters.followersMin) ?? undefined,
        followersMax: amountOf(filters.followersMax) ?? undefined,
        engagementMin: filters.engagementMin > 0 ? filters.engagementMin : undefined,
        nicheId: filters.nicheId || undefined,
        country: filters.country || undefined,
        languageId: filters.languageId || undefined,
        priceMax: amountOf(filters.priceMax) ?? undefined,
        sort,
        page,
        pageSize: PAGE_SIZE,
      }),
    [filters, sort, page],
  );
  const saved = useData(isBrand ? "brand:saved" : null, () => ds.creators.listSaved());
  const openCampaigns = useData(isBrand ? "brand:open-campaigns" : null, () => ds.campaigns.listMine("open"));
  const toggleSave = useAction(async (card: CreatorCard) => {
    if (card.saved) await ds.creators.unsave(card.id);
    else await ds.creators.save(card.id);
    return true;
  });

  const refresh = () => Promise.all([search.reload(), saved.reload()]);
  const onToggleSave = async (card: CreatorCard) => {
    setSavingId(card.id);
    const ok = await toggleSave.run(card);
    if (ok) await refresh();
    setSavingId(null);
  };

  const campaignTitles = Object.fromEntries((openCampaigns.data?.rows ?? []).map((row) => [row.campaign.id, textOf(row.campaign, "title", locale)]));
  const cards = view === "saved" ? (saved.data ?? []) : (search.data?.items ?? []);
  const active = view === "saved" ? saved : search;
  const total = search.data?.total;

  const grid = (
    <div className="grid grid-cols-[repeat(auto-fit,minmax(min(100%,320px),1fr))] gap-4">
      {cards.map((card) => (
        <CreatorResultCard
          key={card.id}
          card={card}
          canAct={isBrand}
          campaignTitles={campaignTitles}
          openCampaignCount={openCampaigns.data?.rows.length ?? 0}
          busy={savingId === card.id}
          onInvite={() => {
            setInviting(card.id);
            setDialogOpen(true);
          }}
          onToggleSave={() => void onToggleSave(card)}
        />
      ))}
    </div>
  );

  // Without follower and engagement numbers there is one order, newest first, and nothing to choose.
  const sortControl = hasCreatorStats && (
    <label className="flex items-center gap-2 text-sm">
      {t("brandCommon.sortBy")}
      <select
        className="select h-11 w-auto"
        value={sort}
        onChange={(event) => {
          setSort(event.target.value as CreatorSort);
          setPage(1);
        }}
      >
        {SORTS.map((option) => (
          <option key={option.id} value={option.id}>
            {t(option.label)}
          </option>
        ))}
      </select>
    </label>
  );

  return (
    <PageContainer>
      <PageHeader
        title={view === "saved" ? t("brandSearch.savedTitle") : t("pages.creatorSearch")}
        description={
          view === "saved"
            ? t("brandSearch.savedSubtitle")
            : hasCreatorStats
              ? t(isBrand ? "brandSearch.subtitle" : "brandSearch.subtitleAdmin")
              : t(isBrand ? "brandSearch.subtitleNoStats" : "brandSearch.subtitleAdminNoStats")
        }
        actions={
          isBrand && (
            <Button variant="outline" aria-pressed={view === "saved"} onClick={() => setView(view === "saved" ? "search" : "saved")}>
              {view === "saved" ? t("brandSearch.backToSearch") : t("brandSearch.savedShortlist", { count: format.number(saved.data?.length ?? 0) })}
            </Button>
          )
        }
      />
      <ErrorAlert error={toggleSave.error} />

      {view === "saved" ? (
        <section className="flex flex-col gap-4">
          <ErrorAlert error={saved.error} onRetry={saved.reload} />
          {!saved.data && saved.loading && <LoadingBlocks rows={2} />}
          {saved.data && cards.length === 0 && (
            <EmptyState
              title={t("brandSearch.savedEmptyTitle")}
              description={t("brandSearch.savedEmptyBody")}
              action={
                <Button variant="outline" onClick={() => setView("search")}>
                  {t("brandSearch.backToSearch")}
                </Button>
              }
            />
          )}
          {cards.length > 0 && grid}
        </section>
      ) : (
        <SplitLayout
          sideFirst
          side={
            <SearchFilters
              withStats={hasCreatorStats}
              filters={filters}
              lists={reference.lists}
              total={total}
              onChange={(next) => {
                setFilters(next);
                setPage(1);
              }}
              onShow={() => resultsRef.current?.scrollIntoView({ behavior: "smooth", block: "start" })}
            />
          }
        >
          <section ref={resultsRef} className="flex scroll-mt-4 flex-col gap-4" aria-label={t("brandSearch.results")}>
            <div className="flex flex-wrap items-center justify-between gap-3">
              <span className="text-base-content/70" role="status">
                {total === undefined ? t("common.loading") : total === 1 ? t("brandSearch.matchOne") : t("brandSearch.matchCount", { count: format.number(total) })}
              </span>
              {sortControl}
            </div>
            <ErrorAlert error={active.error} onRetry={active.reload} />
            {!search.data && search.loading && <LoadingBlocks rows={2} />}
            {search.data && cards.length === 0 && (
              <EmptyState
                title={t("brandSearch.emptyTitle")}
                description={t(hasCreatorStats ? "brandSearch.emptyBody" : "brandSearch.emptyBodyNoStats")}
                action={
                  <Button variant="outline" onClick={() => setFilters(NO_FILTERS)}>
                    {t("brandSearch.clear")}
                  </Button>
                }
              />
            )}
            {cards.length > 0 && grid}
            {hasCreatorStats && <p className="text-sm text-base-content/70">{t("brandSearch.footnote")}</p>}
            {search.data && <Pagination className="self-center" page={search.data.page} pageCount={search.data.pageCount} onPageChange={setPage} />}
          </section>
        </SplitLayout>
      )}

      {isBrand && inviting && (
        <InviteToCampaignDialog creatorId={inviting} open={dialogOpen} onClose={() => setDialogOpen(false)} onInvited={() => void refresh()} />
      )}
    </PageContainer>
  );
}
