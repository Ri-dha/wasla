"use client";

import Link from "next/link";
import { useState } from "react";
import { PageContainer } from "@/components/layout/PageContainer";
import { PageHeader } from "@/components/layout/PageHeader";
import { StatusBadge } from "@/components/shared/StatusBadge";
import { Button } from "@/components/ui/button";
import { useI18n, type I18nKey } from "@/i18n/I18nProvider";
import { getDataSource, textOf, type ApplicantTab, type CampaignCounts } from "@/lib/data";
import { useAction, useData } from "@/lib/data/hooks";
import { routes } from "@/lib/routes";
import { cn } from "@/lib/utils";
import { ApplicantsPanel } from "./ApplicantsPanel";
import { CampaignBrief } from "./CampaignBrief";
import { ConfirmDialog, ErrorAlert, LoadingBlocks, platformKey, SuccessAlert, typeKey, useFormat } from "./shared";

type Tab = ApplicantTab | "brief";
const TABS: { id: Tab; label: I18nKey; count?: keyof CampaignCounts }[] = [
  { id: "applicants", label: "brandApplicants.tabApplicants", count: "applicants" },
  { id: "shortlist", label: "brandApplicants.tabShortlist", count: "shortlisted" },
  { id: "invited", label: "brandApplicants.tabInvited", count: "invited" },
  { id: "rejected", label: "brandApplicants.tabRejected", count: "rejected" },
  { id: "brief", label: "brandApplicants.tabBrief" },
];

/** A brand's campaign page: its applicants, shortlist, invitations and brief (/campaigns/[id] for a brand). */
export function CampaignApplicants({ campaignId }: { campaignId: string }) {
  const { t, locale } = useI18n();
  const format = useFormat();
  const ds = getDataSource();
  const { data, loading, error, reload } = useData(`brand:campaign:${campaignId}`, () => ds.campaigns.get(campaignId), [campaignId]);
  const [tab, setTab] = useState<Tab>("applicants");
  const [asking, setAsking] = useState(false);
  const [closed, setClosed] = useState(false);
  const close = useAction(() => ds.campaigns.close(campaignId));

  const crumbs = (last: string) => [{ label: t("pages.brandCampaigns"), href: routes.campaigns(locale) }, { label: last }];

  if (!data) {
    return (
      <PageContainer>
        <PageHeader title={t("pages.campaignApplicants")} breadcrumbs={crumbs(t("pages.campaignApplicants"))} />
        {loading ? <LoadingBlocks /> : <ErrorAlert error={error} onRetry={reload} />}
      </PageContainer>
    );
  }

  const { campaign, counts } = data;
  const title = textOf(campaign, "title", locale);
  const summary: string[] = [];
  if (campaign.platforms.length) summary.push(format.commas(campaign.platforms.map((p) => t(platformKey[p]))));
  if (campaign.deliverableTypes.length) summary.push(format.commas(campaign.deliverableTypes.map((d) => t(typeKey[d]))));
  if (campaign.budgetMin !== null && campaign.budgetMax !== null) {
    summary.push(t("brandApplicants.perCreator", { budget: format.moneyRange(campaign.budgetMin, campaign.budgetMax) }));
  }
  if (campaign.state === "open" && campaign.applicationDeadline) summary.push(t("brandApplicants.closes", { date: format.day(campaign.applicationDeadline) }));
  else if (campaign.closedAt) summary.push(t("brandApplicants.closedOn", { date: format.day(campaign.closedAt) }));

  const closeNow = async () => {
    const result = await close.run();
    if (!result) return;
    setAsking(false);
    setClosed(true);
    await reload();
  };

  const inviteHref = `${routes.creators(locale)}?campaign=${encodeURIComponent(campaign.id)}`;
  const editable = campaign.state === "draft" || campaign.state === "open";

  return (
    <PageContainer>
      <PageHeader
        breadcrumbs={crumbs(title)}
        title={
          <span className="flex flex-wrap items-center gap-3">
            {title}
            <StatusBadge kind="campaign" state={campaign.state} className="font-normal" />
          </span>
        }
        description={summary.length ? <bdi>{summary.join(" · ")}</bdi> : undefined}
        actions={
          <>
            {editable && (
              <Link href={routes.campaignEdit(locale, campaign.id)} className="btn btn-outline min-h-11">
                {t("brandApplicants.edit")}
              </Link>
            )}
            {campaign.state === "open" && (
              <>
                <Link href={inviteHref} className="btn btn-outline min-h-11">
                  {t("brandApplicants.invite")}
                </Link>
                <Button variant="ghost" onClick={() => setAsking(true)}>
                  {t("brandApplicants.closeEarly")}
                </Button>
              </>
            )}
            {(campaign.state === "closed" || campaign.state === "completed") && (
              <Link href={routes.campaignReport(locale, campaign.id)} className="btn btn-outline min-h-11">
                {t("brandApplicants.report")}
              </Link>
            )}
          </>
        }
      />

      {closed && <SuccessAlert>{t("brandApplicants.closedNotice")}</SuccessAlert>}
      {campaign.closingNote && (
        <div role="note" className="alert alert-warning alert-soft text-base-content">
          <span>
            <strong>{t("brandApplicants.closedByAdmin")}</strong> {t("brandApplicants.closedByAdminNote")} <bdi dir="auto">{campaign.closingNote}</bdi>
          </span>
        </div>
      )}
      {campaign.state === "draft" && (
        <div role="status" className="alert alert-warning alert-soft text-base-content">
          <span>{t("brandApplicants.draftNotice")}</span>
          <Link href={routes.campaignEdit(locale, campaign.id)} className="btn btn-outline btn-sm min-h-9">
            {t("brandApplicants.finishDraft")}
          </Link>
        </div>
      )}

      <div className="overflow-x-auto">
        <div role="tablist" aria-label={t("brandApplicants.tabsLabel")} className="tabs-border tabs flex-nowrap">
          {TABS.map(({ id, label, count }) => (
            <button
              key={id}
              type="button"
              role="tab"
              aria-selected={tab === id}
              className={cn("tab min-h-11 flex-nowrap whitespace-nowrap", tab === id && "tab-active")}
              onClick={() => setTab(id)}
            >
              {t(label)}
              {count && counts && <span className="ms-1">({format.number(counts[count])})</span>}
            </button>
          ))}
        </div>
      </div>

      {tab === "brief" ? <CampaignBrief detail={data} /> : <ApplicantsPanel key={tab} campaign={campaign} tab={tab} onChanged={() => void reload()} />}

      <ConfirmDialog
        open={asking}
        title={t("brandApplicants.closeTitle")}
        body={t("brandApplicants.closeBody")}
        confirmLabel={t("brandApplicants.closeEarly")}
        pending={close.pending}
        error={close.error}
        onConfirm={closeNow}
        onClose={() => {
          setAsking(false);
          close.clearError();
        }}
      />
    </PageContainer>
  );
}
