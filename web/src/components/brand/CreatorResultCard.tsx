"use client";

import { StatusBadge } from "@/components/shared/StatusBadge";
import { Card } from "@/components/ui/card";
import { useI18n } from "@/i18n/I18nProvider";
import { textOf, type CreatorCard } from "@/lib/data";
import { cn } from "@/lib/utils";
import { CreatorName } from "./CreatorName";
import { Avatar, platformKey, typeKey, useFormat, useReference } from "./shared";

/** One creator in the search results or the saved shortlist. */
export function CreatorResultCard({
  card,
  handle,
  canAct,
  campaignTitles,
  openCampaignCount,
  busy,
  onInvite,
  onToggleSave,
}: {
  card: CreatorCard;
  handle: string | null | undefined;
  /** False for an admin: no invite or save. */
  canAct: boolean;
  /** Titles of the brand's open campaigns, by id. */
  campaignTitles: Record<string, string>;
  openCampaignCount: number;
  busy: boolean;
  onInvite: () => void;
  onToggleSave: () => void;
}) {
  const { t, locale } = useI18n();
  const format = useFormat();
  const reference = useReference();
  const name = textOf(card, "displayName", locale);
  const primary = card.primary;
  const invited = card.invitedCampaignIds.filter((id) => campaignTitles[id]);
  const canInvite = openCampaignCount === 0 || invited.length < openCampaignCount;
  const about = [
    format.commas(card.nicheIds.map(reference.niche)),
    reference.city(card.cityId),
    format.commas(card.languageIds.map(reference.language)),
  ].filter(Boolean);

  const figure = "text-lg font-semibold tabular-nums";
  return (
    <Card className="gap-3 p-5">
      <article className="contents">
        <div className="flex items-start justify-between gap-3">
          <div className="flex min-w-0 items-center gap-3">
            <Avatar name={name} image={card.photo} />
            <div className="min-w-0">
              <h3>
                <CreatorName name={name} handle={handle} />
              </h3>
              <p className="text-sm text-base-content/70">{about.join(" · ")}</p>
            </div>
          </div>
          <StatusBadge kind="verification" state={card.verified ? "verified" : "unverified"} />
        </div>
        <dl className="grid grid-cols-3 gap-x-3 gap-y-1 text-sm">
          <div>
            <dt className="text-base-content/70">{t("brandSearch.followers")}</dt>
            <dd className={figure}>{primary ? format.number(primary.followers) : t("brandCommon.none")}</dd>
          </div>
          <div>
            <dt className="text-base-content/70">{t("brandSearch.engagement")}</dt>
            <dd className={figure}>{primary ? <bdi>{format.percent(primary.engagementRate)}</bdi> : t("brandCommon.none")}</dd>
          </div>
          <div>
            <dt className="text-base-content/70">
              {card.startingRate ? t("brandSearch.rateFrom", { format: t(typeKey[card.startingRate.format]) }) : t("brandSearch.rate")}
            </dt>
            <dd className={figure}>{card.startingRate ? <bdi>{format.compactMoney(card.startingRate.price)}</bdi> : t("brandCommon.none")}</dd>
          </div>
        </dl>
        {primary ? (
          <p className={cn("text-sm", primary.stale ? "font-medium text-accent" : "text-base-content/70")}>
            {t(platformKey[primary.platform])} ·{" "}
            {primary.ageDays === null
              ? t("brandSearch.statsNever")
              : primary.stale
                ? t("brandSearch.statsOld", { days: format.number(primary.ageDays) })
                : t("brandSearch.statsUpdated", { when: format.ago(primary.ageDays) })}
          </p>
        ) : (
          <p className="text-sm text-base-content/70">{t("brandCommon.noAccount")}</p>
        )}
        {canAct && invited.length > 0 && (
          <ul className="flex flex-wrap gap-2">
            {invited.map((id) => (
              <li key={id} className="badge h-auto min-h-6 py-1 whitespace-normal badge-neutral">
                {t("brandSearch.invitedTo", { campaign: campaignTitles[id] })}
              </li>
            ))}
          </ul>
        )}
        {canAct && (
          <div className="mt-auto flex flex-wrap items-center gap-2">
            {canInvite && (
              <button type="button" className={cn("btn btn-sm min-h-9", invited.length ? "btn-outline" : "btn-primary")} onClick={onInvite}>
                {t("brandSearch.invite")}
              </button>
            )}
            <button
              type="button"
              className={cn("btn btn-outline btn-sm min-h-9", card.saved && "btn-active")}
              aria-pressed={card.saved}
              aria-label={t(card.saved ? "brandSearch.unsaveOf" : "brandSearch.saveOf", { name })}
              disabled={busy}
              onClick={onToggleSave}
            >
              {card.saved ? t("brandSearch.saved") : t("brandSearch.save")}
            </button>
          </div>
        )}
      </article>
    </Card>
  );
}
