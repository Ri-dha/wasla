"use client";

import type { ReactNode } from "react";
import { Card } from "@/components/ui/card";
import { useI18n } from "@/i18n/I18nProvider";
import { textOf, type CampaignDetail } from "@/lib/data";
import { platformKey, typeKey, useFormat, useReference } from "./shared";

/** The Brief tab: everything the brand wrote for the campaign, as creators see it. */
export function CampaignBrief({ detail }: { detail: CampaignDetail }) {
  const { t, locale } = useI18n();
  const format = useFormat();
  const reference = useReference();
  const { campaign, counts } = detail;
  const notSet = <span className="text-base-content/70">{t("brandCommon.notSet")}</span>;
  const brief = textOf(campaign, "brief", locale);

  const rows: [string, ReactNode][] = [
    [t("brandApplicants.briefPlatforms"), campaign.platforms.length ? format.commas(campaign.platforms.map((p) => t(platformKey[p]))) : notSet],
    [t("brandApplicants.briefTypes"), campaign.deliverableTypes.length ? format.commas(campaign.deliverableTypes.map((d) => t(typeKey[d]))) : notSet],
    [
      t("brandApplicants.briefBudget"),
      campaign.budgetMin !== null && campaign.budgetMax !== null ? (
        <bdi className="tabular-nums">{format.moneyRange(campaign.budgetMin, campaign.budgetMax)}</bdi>
      ) : (
        notSet
      ),
    ],
    [t("brandApplicants.briefNiches"), campaign.nicheIds.length ? format.commas(campaign.nicheIds.map(reference.niche)) : notSet],
    [t("brandApplicants.briefCountry"), reference.country(campaign.targetCountry)],
    [t("brandApplicants.briefFollowers"), campaign.followerMin > 0 ? format.number(campaign.followerMin) : t("brandApplicants.briefNoMinimum")],
    [t("brandApplicants.briefDeadline"), campaign.applicationDeadline ? format.fullDay(campaign.applicationDeadline) : notSet],
    [t("brandApplicants.briefContentDue"), campaign.contentDueDate ? format.fullDay(campaign.contentDueDate) : notSet],
    [t("brandApplicants.briefPublished"), campaign.publishedAt ? format.fullDay(campaign.publishedAt) : notSet],
  ];
  if (campaign.closedAt) rows.push([t("brandApplicants.briefClosed"), format.fullDay(campaign.closedAt)]);
  if (counts) rows.push([t("brandApplicants.briefDeals"), format.number(counts.deals)]);

  return (
    <div className="flex flex-wrap items-start gap-6">
      <Card className="min-w-0 grow-[999] basis-[520px] gap-4 p-5 sm:p-7">
        <h2 className="text-xl font-semibold">{t("brandApplicants.briefTitle")}</h2>
        {brief ? <p className="whitespace-pre-line">{brief}</p> : <p className="text-base-content/70">{t("brandCommon.notSet")}</p>}
        {campaign.requirements.length > 0 && (
          <>
            <h3 className="font-semibold">{t("brandApplicants.briefRequirements")}</h3>
            <ul className="list-disc space-y-1 ps-5">
              {campaign.requirements.map((line, i) => (
                <li key={i}>{line}</li>
              ))}
            </ul>
          </>
        )}
      </Card>
      <Card className="min-w-0 grow basis-[300px] gap-4 p-5">
        <h2 className="text-xl font-semibold">{t("brandApplicants.briefDetails")}</h2>
        <dl className="grid grid-cols-[max-content_1fr] gap-x-6 gap-y-2 text-sm">
          {rows.map(([label, value]) => (
            <div key={label} className="contents">
              <dt className="text-base-content/70">{label}</dt>
              <dd>{value}</dd>
            </div>
          ))}
        </dl>
      </Card>
    </div>
  );
}
