"use client";

import Link from "next/link";
import { useState } from "react";
import { EmptyState } from "@/components/layout/EmptyState";
import { PageContainer } from "@/components/layout/PageContainer";
import { PageHeader } from "@/components/layout/PageHeader";
import { DataTable } from "@/components/shared/DataTable";
import { Money } from "@/components/shared/Money";
import { StatusBadge } from "@/components/shared/StatusBadge";
import { Button, buttonVariants } from "@/components/ui/button";
import { useI18n } from "@/i18n/I18nProvider";
import { getDataSource, textOf, type ApplicationState, type MyApplicationRow, type MyApplications as MyApplicationsData } from "@/lib/data";
import { useAction, useData } from "@/lib/data/hooks";
import { routes } from "@/lib/routes";
import { AccountBanners } from "./AccountBanners";
import { WithdrawDialog } from "./CampaignApplyPanel";
import { Avatar, BudgetRange, Dialog, DotList, ErrorNotice, LoadingBlocks, Notice, formatKey, platformKey, useFormat } from "./common";
import { InvitationAccept } from "./InvitationAccept";

type Tab = keyof MyApplicationsData["counts"];
const TABS: Tab[] = ["all", "waiting", "shortlisted", "accepted", "rejected", "withdrawn"];
const TAB_STATE: Record<Exclude<Tab, "all">, ApplicationState> = {
  waiting: "applied",
  shortlisted: "shortlisted",
  accepted: "accepted",
  rejected: "rejected",
  withdrawn: "withdrawn",
};

/** The creator's applications and invitations (/applications). */
export function MyApplications() {
  const { t, locale } = useI18n();
  const format = useFormat();
  const ds = getDataSource();
  const { data, loading, error, reload } = useData("my-applications", () => ds.applications.listMine(), []);
  const [tab, setTab] = useState<Tab>("all");
  const [withdrawing, setWithdrawing] = useState<MyApplicationRow | null>(null);
  const [declining, setDeclining] = useState<MyApplicationRow | null>(null);
  const [accepting, setAccepting] = useState<MyApplicationRow | null>(null);
  const [done, setDone] = useState<"withdrawn" | "declined" | "accepted" | null>(null);

  const withdraw = useAction(async (row: MyApplicationRow) => {
    await ds.applications.withdraw(row.application.id);
    setWithdrawing(null);
    await reload();
    setDone("withdrawn");
  });
  const decline = useAction(async (row: MyApplicationRow) => {
    await ds.applications.declineInvitation(row.application.id);
    setDeclining(null);
    await reload();
    setDone("declined");
  });

  const rows = data ? (tab === "all" ? data.rows : data.rows.filter((row) => row.application.state === TAB_STATE[tab])) : [];
  const campaignLine = (row: MyApplicationRow) =>
    `${row.campaign.platforms.map((p) => t(platformKey(p))).join(t("creatorCommon.listSeparator"))} ${row.campaign.deliverableTypes.map((f) => t(formatKey(f))).join(t("creatorCommon.listSeparator"))}`;

  return (
    <PageContainer>
      <AccountBanners />
      <PageHeader title={t("nav.applications")} description={t("creatorApplications.subtitle")} />
      {!data ? (
        loading ? (
          <LoadingBlocks />
        ) : (
          <ErrorNotice error={error} />
        )
      ) : (
        <>
          {done && <Notice>{t(`creatorCampaign.done_${done}`)}</Notice>}

          {data.invitations.length > 0 && (
            <section className="flex flex-col gap-3">
              <h2 className="text-xl font-semibold">{t("creatorApplications.invitations")}</h2>
              {data.invitations.map((row) => {
                const brandName = textOf(row.brand, "name", locale);
                const title = textOf(row.campaign, "title", locale);
                return (
                  <div key={row.application.id} className="card flex-row flex-wrap items-center justify-between gap-4 border border-primary bg-base-100 p-5">
                    <div className="flex min-w-0 flex-[1_1_320px] items-center gap-3">
                      <Avatar name={brandName} image={row.brand.logo} shape="brand" />
                      <div className="min-w-0">
                        <div className="font-semibold">{t("creatorApplications.invitedYou", { brand: brandName, campaign: title })}</div>
                        <div className="text-sm text-base-content/70">
                          <DotList
                            items={[
                              campaignLine(row),
                              <BudgetRange key="budget" min={row.campaign.budgetMin} max={row.campaign.budgetMax} />,
                              row.campaign.applicationDeadline && t("creatorCommon.replyBy", { date: format.day(row.campaign.applicationDeadline) }),
                            ]}
                          />
                        </div>
                      </div>
                    </div>
                    <div className="flex flex-wrap items-center gap-2">
                      <Button
                        size="sm"
                        onClick={() => {
                          setDone(null);
                          setAccepting(row);
                        }}
                      >
                        {t("creatorApplications.accept")}
                      </Button>
                      <Link href={routes.campaign(locale, row.campaign.id)} className={buttonVariants({ variant: "outline", size: "sm" })}>
                        {t("creatorApplications.viewCampaign")}
                      </Link>
                      <Button
                        variant="ghost"
                        size="sm"
                        onClick={() => {
                          setDone(null);
                          decline.clearError();
                          setDeclining(row);
                        }}
                      >
                        {t("creatorCampaign.decline")}
                      </Button>
                    </div>
                  </div>
                );
              })}
            </section>
          )}

          <section className="flex flex-col gap-3">
            <h2 className="text-xl font-semibold">{t("creatorApplications.yours")}</h2>
            {data.counts.all === 0 ? (
              <EmptyState
                title={t("creatorApplications.emptyTitle")}
                description={t("creatorApplications.emptyBody")}
                action={
                  <Link href={routes.campaigns(locale)} className={buttonVariants()}>
                    {t("creatorDashboard.browse")}
                  </Link>
                }
              />
            ) : (
              <>
                <div className="overflow-x-auto">
                  <div role="tablist" aria-label={t("creatorApplications.yours")} className="tabs-border tabs flex-nowrap">
                    {TABS.filter((id) => id !== "withdrawn" || data.counts.withdrawn > 0).map((id) => (
                      <button
                        key={id}
                        type="button"
                        role="tab"
                        aria-selected={tab === id}
                        className={`tab min-h-11 whitespace-nowrap ${tab === id ? "tab-active" : ""}`}
                        onClick={() => setTab(id)}
                      >
                        {t(`creatorApplications.tab_${id}`, { count: format.number(data.counts[id]) })}
                      </button>
                    ))}
                  </div>
                </div>
                <DataTable<MyApplicationRow>
                  caption={t("creatorApplications.yours")}
                  rows={rows}
                  rowKey={(row) => row.application.id}
                  empty={<EmptyState title={t("creatorApplications.tabEmpty")} />}
                  columns={[
                    {
                      id: "campaign",
                      header: t("creatorApplications.colCampaign"),
                      rowHeader: true,
                      className: "min-w-48",
                      cell: (row) => (
                        <Link href={routes.campaign(locale, row.campaign.id)} className="link-hover link font-semibold">
                          {textOf(row.campaign, "title", locale)}
                        </Link>
                      ),
                    },
                    { id: "brand", header: t("creatorApplications.colBrand"), className: "min-w-32", cell: (row) => textOf(row.brand, "name", locale) },
                    {
                      id: "price",
                      header: t("creatorCampaign.yourPrice"),
                      numeric: true,
                      cell: (row) => (row.application.proposedPrice !== null ? <Money amount={row.application.proposedPrice} /> : "—"),
                    },
                    { id: "applied", header: t("creatorApplications.colApplied"), className: "whitespace-nowrap", cell: (row) => format.day(row.application.createdAt) },
                    { id: "state", header: t("creatorApplications.colState"), cell: (row) => <StatusBadge kind="application" state={row.application.state} /> },
                    {
                      id: "action",
                      header: <span className="sr-only">{t("creatorApplications.colAction")}</span>,
                      cell: (row) => {
                        const { state, dealId } = row.application;
                        if (state === "accepted" && dealId) {
                          const reviewing = row.dealState === "negotiating";
                          const working = row.dealState === "active" || row.dealState === "in_review";
                          return (
                            <Link
                              href={working ? routes.dealWork(locale, dealId) : routes.deal(locale, dealId)}
                              className={buttonVariants({ variant: reviewing ? "default" : "outline", size: "sm", className: "whitespace-nowrap" })}
                            >
                              {reviewing ? t("creatorApplications.reviewTerms") : t("creatorCommon.openDeal")}
                            </Link>
                          );
                        }
                        if (state === "accepted") return <span className="text-sm whitespace-normal text-base-content/70">{t("creatorApplications.dealSoon")}</span>;
                        if (state === "applied" || state === "shortlisted") {
                          return (
                            <Button
                              variant="ghost"
                              size="sm"
                              onClick={() => {
                                setDone(null);
                                withdraw.clearError();
                                setWithdrawing(row);
                              }}
                            >
                              {t("creatorCommon.withdraw")}
                              <span className="sr-only">{textOf(row.campaign, "title", locale)}</span>
                            </Button>
                          );
                        }
                        if (state === "withdrawn" && row.campaign.state === "open") {
                          return (
                            <Link href={routes.campaign(locale, row.campaign.id)} className={buttonVariants({ variant: "ghost", size: "sm", className: "whitespace-nowrap" })}>
                              {t("creatorCampaign.applyAgain")}
                              <span className="sr-only">{textOf(row.campaign, "title", locale)}</span>
                            </Link>
                          );
                        }
                        return null;
                      },
                    },
                  ]}
                />
              </>
            )}
          </section>
        </>
      )}

      <WithdrawDialog
        open={withdrawing !== null}
        onClose={() => setWithdrawing(null)}
        pending={withdraw.pending}
        error={withdraw.error}
        onConfirm={() => withdrawing && void withdraw.run(withdrawing)}
      />
      <Dialog
        open={declining !== null}
        onClose={() => setDeclining(null)}
        title={t("creatorCampaign.declineTitle")}
        actions={
          <>
            <Button variant="ghost" onClick={() => setDeclining(null)}>
              {t("creatorCommon.cancel")}
            </Button>
            <Button variant="danger" disabled={decline.pending} onClick={() => declining && void decline.run(declining)}>
              {decline.pending && <span className="loading loading-spinner loading-xs" />}
              {t("creatorCampaign.decline")}
            </Button>
          </>
        }
      >
        <p className="text-sm text-base-content/70">{declining && t("creatorCampaign.declineBody", { brand: textOf(declining.brand, "name", locale) })}</p>
        <ErrorNotice error={decline.error} />
      </Dialog>
      <Dialog
        open={accepting !== null}
        onClose={() => setAccepting(null)}
        title={accepting ? t("creatorApplications.acceptTitle", { campaign: textOf(accepting.campaign, "title", locale) }) : ""}
      >
        {accepting && (
          <InvitationAccept
            applicationId={accepting.application.id}
            budgetMin={accepting.campaign.budgetMin}
            budgetMax={accepting.campaign.budgetMax}
            suggestedPrice={null}
            onAccepted={async () => {
              setAccepting(null);
              await reload();
              setDone("accepted");
            }}
            extra={
              <Button variant="ghost" onClick={() => setAccepting(null)}>
                {t("creatorCommon.cancel")}
              </Button>
            }
          />
        )}
      </Dialog>
    </PageContainer>
  );
}
