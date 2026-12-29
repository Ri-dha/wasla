"use client";

import Link from "next/link";
import { useState } from "react";
import { InviteToCampaignDialog } from "@/components/brand/InviteToCampaignDialog";
import { EmptyState } from "@/components/layout/EmptyState";
import { PageContainer } from "@/components/layout/PageContainer";
import { DataTable } from "@/components/shared/DataTable";
import { CheckIcon, ShieldIcon } from "@/components/shared/icons";
import { Money } from "@/components/shared/Money";
import { StatusBadge } from "@/components/shared/StatusBadge";
import { Button, buttonVariants } from "@/components/ui/button";
import { Card } from "@/components/ui/card";
import { useI18n } from "@/i18n/I18nProvider";
import { useAuth } from "@/lib/auth/AuthProvider";
import { getDataSource, textOf, type CreatorProfileView, type Platform, type RateCard } from "@/lib/data";
import { useAction, useData } from "@/lib/data/hooks";
import { useCreatorStats } from "@/lib/data/platforms";
import { routes } from "@/lib/routes";
import { Avatar, DotList, ErrorNotice, LoadingBlocks, Notice, PLATFORMS, formatKey, platformKey, useCopy, useReference } from "./common";
import { PlatformStats } from "./ProfilePlatformStats";

/** A creator's public profile (/creators/[handle]); open to signed-out visitors. */
export function CreatorPublicProfile({ handle }: { handle: string }) {
  const { t, tError } = useI18n();
  const { user } = useAuth();
  const ds = getDataSource();
  // The viewer changes what comes back (a brand gets `viewer`), so the session is part of the key.
  const { data, loading, error, reload } = useData(`public-creator:${handle}:${user?.id ?? "anon"}`, () => ds.profiles.getPublicCreator(handle), [handle, user?.id]);

  if (!data) {
    return (
      <PageContainer>
        {loading ? (
          <LoadingBlocks />
        ) : error?.code === "not_found" ? (
          <EmptyState title={t("creatorProfile.notFoundTitle")} description={t("creatorProfile.notFoundBody")} />
        ) : (
          <EmptyState title={tError(error?.code)} />
        )}
      </PageContainer>
    );
  }
  return <Profile view={data} handle={handle} reload={reload} />;
}

function Profile({ view, handle, reload }: { view: CreatorProfileView; handle: string; reload: () => Promise<void> }) {
  const { t, locale } = useI18n();
  const reference = useReference();
  const { profile, accounts, rateCards } = view;
  // Platform stats are shown only while a platform can be connected at all.
  const withStats = useCreatorStats().on;
  const connected = PLATFORMS.filter((p) => withStats && accounts.some((a) => a.platform === p && a.status === "connected" && a.latest));
  const [picked, setPicked] = useState<Platform | null>(null);
  const platform = picked && connected.includes(picked) ? picked : (connected[0] ?? null);
  const account = accounts.find((a) => a.platform === platform) ?? null;
  const name = textOf(profile, "displayName", locale);

  const order = (rate: RateCard) => PLATFORMS.indexOf(rate.platform);
  const rates = [...rateCards].sort((a, b) => order(a) - order(b) || b.price - a.price);

  return (
    <PageContainer>
      <Card className="flex-row flex-wrap items-start justify-between gap-6 p-5 sm:p-7">
        <div className="flex min-w-0 flex-[1_1_420px] flex-wrap items-start gap-5">
          <Avatar name={name} image={profile.photo} size="lg" />
          <div className="flex min-w-0 flex-[1_1_240px] flex-col gap-2">
            <div className="flex flex-wrap items-center gap-3">
              <h1 className="text-3xl leading-tight font-bold tracking-tight rtl:tracking-normal">{name}</h1>
              {view.verified ? (
                <span className="badge gap-1 whitespace-nowrap badge-soft badge-success">
                  <ShieldIcon width={14} height={14} />
                  {t("status.verification_verified")}
                </span>
              ) : (
                <StatusBadge kind="verification" state="unverified" />
              )}
            </div>
            <p className="text-base-content/70">
              <DotList
                items={[
                  textOf(profile, "personName", locale),
                  [profile.cityId && reference.label("cities", profile.cityId), reference.label("countries", profile.country)].filter(Boolean).join(t("creatorCommon.listSeparator")),
                  profile.languageIds.map((id) => reference.label("languages", id)).join(t("creatorCommon.listSeparator")),
                ]}
              />
            </p>
            {profile.nicheIds.length > 0 && (
              <ul className="flex flex-wrap gap-1.5" aria-label={t("creatorProfile.niches")}>
                {profile.nicheIds.map((id) => (
                  <li key={id} className="badge badge-neutral">
                    {reference.label("niches", id)}
                  </li>
                ))}
              </ul>
            )}
            {profile.bio.trim() && <p dir="auto" className="max-w-[60ch] whitespace-pre-line">{textOf(profile, "bio", locale)}</p>}
          </div>
        </div>
        <ViewerActions view={view} handle={handle} reload={reload} />
      </Card>

      {connected.length === 0 ? (
        <EmptyState title={t("creatorProfile.noPlatformsTitle")} description={t("creatorProfile.noPlatformsBody")} />
      ) : (
        <>
          <div role="tablist" aria-label={t("creatorProfile.platformTabs")} className="tabs-box tabs self-start">
            {PLATFORMS.map((p) => {
              const on = connected.includes(p);
              return (
                <button
                  key={p}
                  type="button"
                  role="tab"
                  id={`platform-tab-${p}`}
                  aria-selected={p === platform}
                  aria-controls="platform-panel"
                  disabled={!on}
                  className={`tab min-h-11 ${p === platform ? "tab-active" : ""} ${on ? "" : "tab-disabled"}`}
                  onClick={() => setPicked(p)}
                >
                  {on ? t(platformKey(p)) : t("creatorProfile.tabNotConnected", { platform: t(platformKey(p)) })}
                </button>
              );
            })}
          </div>
          {account && platform && (
            <div role="tabpanel" id="platform-panel" aria-labelledby={`platform-tab-${platform}`}>
              <PlatformStats account={account} />
            </div>
          )}
        </>
      )}

      <section className="flex flex-col gap-4">
        <h2 className="text-xl font-semibold">{t("creatorProfile.rateCard")}</h2>
        <DataTable
          caption={t("creatorProfile.rateCard")}
          rows={rates}
          rowKey={(rate) => rate.id}
          empty={<EmptyState title={t("creatorProfile.noRatesTitle")} description={t("creatorProfile.noRatesBody")} />}
          columns={[
            { id: "platform", header: t("creatorCommon.platform"), rowHeader: true, className: "font-medium", cell: (rate) => t(platformKey(rate.platform)) },
            {
              id: "format",
              header: t("creatorCommon.format"),
              cell: (rate) =>
                rate.quantity > 1 ? t("creatorCommon.formatSet", { format: t(formatKey(rate.format)), count: rate.quantity }) : t(formatKey(rate.format)),
            },
            { id: "price", header: t("creatorCommon.price"), numeric: true, cell: (rate) => <Money amount={rate.price} /> },
          ]}
        />
        {rates.length > 0 && <p className="text-sm text-base-content/70">{t("creatorProfile.rateNote")}</p>}
      </section>
    </PageContainer>
  );
}

/** The buttons beside the header: a brand saves and invites, the owner edits, everyone can copy the link. */
function ViewerActions({ view, handle, reload }: { view: CreatorProfileView; handle: string; reload: () => Promise<void> }) {
  const { t, locale } = useI18n();
  const { user } = useAuth();
  const ds = getDataSource();
  const { state: copyState, copy } = useCopy();
  const [savedNotice, setSavedNotice] = useState<"saved" | "removed" | null>(null);
  const [inviting, setInviting] = useState(false);
  const isOwner = !!user && user.id === view.profile.userId;
  const isBrand = user?.role === "BRAND" && view.viewer !== null;
  const saved = view.viewer?.saved ?? false;

  const toggle = useAction(async () => {
    if (saved) await ds.creators.unsave(view.profile.id);
    else await ds.creators.save(view.profile.id);
    await reload();
    return saved ? ("removed" as const) : ("saved" as const);
  });

  return (
    <div className="flex w-full flex-col items-stretch gap-2 sm:w-56 sm:flex-none">
      {isBrand && (
        <>
          <Button onClick={() => setInviting(true)}>{t("creatorProfile.invite")}</Button>
          <InviteToCampaignDialog creatorId={view.profile.id} open={inviting} onClose={() => setInviting(false)} onInvited={() => void reload()} />
          <Button
            variant="outline"
            aria-pressed={saved}
            disabled={toggle.pending}
            onClick={async () => {
              setSavedNotice(null);
              const result = await toggle.run();
              if (result) setSavedNotice(result);
            }}
          >
            {toggle.pending ? <span className="loading loading-spinner loading-xs" /> : saved && <CheckIcon width={16} height={16} />}
            {saved ? t("creatorProfile.saved") : t("creatorProfile.save")}
          </Button>
          {view.viewer && view.viewer.invitedCampaignIds.length > 0 && (
            <p className="text-sm text-base-content/70">{t("creatorProfile.alreadyInvited", { count: view.viewer.invitedCampaignIds.length })}</p>
          )}
        </>
      )}
      {isOwner && (
        <Link href={routes.profile(locale)} className={buttonVariants()}>
          {t("creatorProfile.editProfile")}
        </Link>
      )}
      <Button variant="ghost" size="sm" onClick={() => copy(`${window.location.origin}${routes.creator(locale, handle)}`)}>
        {copyState === "copied" && <CheckIcon width={16} height={16} />}
        {copyState === "copied" ? t("creatorCommon.linkCopied") : t("creatorCommon.copyProfileLink")}
      </Button>
      <div aria-live="polite" className="empty:hidden">
        {copyState === "failed" && <Notice tone="error">{t("creatorCommon.copyFailed")}</Notice>}
        {savedNotice && <Notice>{savedNotice === "saved" ? t("creatorProfile.savedNotice") : t("creatorProfile.removedNotice")}</Notice>}
        <ErrorNotice error={toggle.error} />
      </div>
    </div>
  );
}
