"use client";

import Link from "next/link";
import { useRouter } from "next/navigation";
import { useState } from "react";
import { EmptyState } from "@/components/layout/EmptyState";
import { DataTable, type Column } from "@/components/shared/DataTable";
import { Money } from "@/components/shared/Money";
import { Pagination } from "@/components/shared/Pagination";
import { StatusBadge } from "@/components/shared/StatusBadge";
import { Card } from "@/components/ui/card";
import { useI18n, type I18nKey } from "@/i18n/I18nProvider";
import {
  getDataSource,
  textOf,
  type ApplicantRow,
  type ApplicantSort,
  type ApplicantTab,
  type Campaign,
  type Platform,
} from "@/lib/data";
import { useAction, useData } from "@/lib/data/hooks";
import { useCreatorStats } from "@/lib/data/platforms";
import { routes } from "@/lib/routes";
import { cn } from "@/lib/utils";
import { CreatorName } from "./CreatorName";
import { SearchIcon } from "./icons";
import { Avatar, ConfirmDialog, ErrorAlert, LoadingBlocks, platformKey, SuccessAlert, useFormat, useReference } from "./shared";

const PAGE_SIZE = 5;
const STAT_SORTS: { id: ApplicantSort; label: I18nKey }[] = [
  { id: "engagement", label: "brandApplicants.sortEngagement" },
  { id: "followers", label: "brandApplicants.sortFollowers" },
];
const PLAIN_SORTS: { id: ApplicantSort; label: I18nKey }[] = [
  { id: "price", label: "brandApplicants.sortPrice" },
  { id: "newest", label: "brandApplicants.sortNewest" },
];

type Decision = "shortlist" | "unshortlist" | "accept" | "reject";

/** One tab of a campaign's applicants: toolbar, table, the selected creator's pitch and paging. */
export function ApplicantsPanel({ campaign, tab, onChanged }: { campaign: Campaign; tab: ApplicantTab; onChanged: () => void }) {
  const { t, tError, locale } = useI18n();
  const format = useFormat();
  const reference = useReference();
  const router = useRouter();
  const ds = getDataSource();

  const [text, setText] = useState("");
  const [platform, setPlatform] = useState<Platform | "">("");
  // Follower and engagement numbers exist only when a platform can be connected.
  const stats = useCreatorStats();
  const hasCreatorStats = stats.on;
  const SORTS = hasCreatorStats ? [...STAT_SORTS, ...PLAIN_SORTS] : PLAIN_SORTS;
  const [pickedSort, setSort] = useState<ApplicantSort | null>(null);
  const sort = pickedSort ?? (hasCreatorStats ? "engagement" : "newest");
  const [page, setPage] = useState(1);
  const [selectedId, setSelectedId] = useState<string | null>(null);
  const [acting, setActing] = useState<string | null>(null);
  const [rejecting, setRejecting] = useState<ApplicantRow | null>(null);
  const [done, setDone] = useState<{ kind: Decision; name: string } | null>(null);

  const { data, loading, error, reload } = useData(
    stats.ready ? `brand:applicants:${campaign.id}:${tab}` : null,
    () => ds.applications.listForCampaign(campaign.id, { tab, text, platform: platform || undefined, sort, page, pageSize: PAGE_SIZE }),
    [text, platform, sort, page],
  );
  const rows = data?.items ?? [];
  const selected = rows.find((row) => row.application.id === selectedId) ?? rows[0] ?? null;
  const nameOf = (row: ApplicantRow) => (row.unavailable ? t("brandApplicants.unavailableCreator") : textOf(row.creator, "displayName", locale));

  const decide = useAction(async (kind: Decision, applicationId: string) => {
    if (kind === "accept") return (await ds.applications.accept(applicationId)).dealId ?? "";
    if (kind === "shortlist") await ds.applications.shortlist(applicationId);
    if (kind === "unshortlist") await ds.applications.removeFromShortlist(applicationId);
    if (kind === "reject") await ds.applications.reject(applicationId);
    return "";
  });

  const run = async (kind: Decision, row: ApplicantRow) => {
    setDone(null);
    setActing(row.application.id);
    const result = await decide.run(kind, row.application.id);
    setActing(null);
    if (result === undefined) return;
    if (kind === "accept" && result) {
      router.push(routes.deal(locale, result));
      return;
    }
    setRejecting(null);
    setDone({ kind, name: nameOf(row) });
    onChanged();
    await reload();
  };

  /** Decisions stop once the campaign is completed (or was never published). */
  const canDecide = campaign.state === "open" || campaign.state === "closed";
  const none = <span className="text-base-content/70">{t("brandCommon.none")}</span>;

  const columns: Column<ApplicantRow>[] = [
    {
      id: "creator",
      header: t("brandApplicants.colCreator"),
      rowHeader: true,
      className: "min-w-48",
      cell: (row) => (
        <div className={cn("flex items-center gap-3 border-s-2 ps-2", selected?.application.id === row.application.id ? "border-primary" : "border-transparent")}>
          <Avatar name={nameOf(row)} image={row.creator.photo} />
          <div className="min-w-0">
            <CreatorName name={nameOf(row)} handle={row.creator.publicHandle} />
            <div className="flex flex-wrap items-center gap-x-2 gap-y-1 text-sm text-base-content/70">
              {row.unavailable ? (
                <span className="badge badge-warning badge-soft badge-sm whitespace-nowrap">{t("brandApplicants.unavailable")}</span>
              ) : (
                <>
                  <span>{[...row.creator.nicheIds.slice(0, 1).map(reference.niche), reference.city(row.creator.cityId)].filter(Boolean).join(" · ")}</span>
                  <StatusBadge kind="verification" state={row.creator.verified ? "verified" : "unverified"} size="sm" />
                </>
              )}
            </div>
          </div>
        </div>
      ),
    },
    {
      id: "followers",
      header: t("brandApplicants.colFollowers"),
      numeric: true,
      cell: ({ creator }) => {
        const accounts = creator.accounts.filter((a) => !platform || a.platform === platform);
        if (accounts.length === 0) return <span className="whitespace-normal text-base-content/70">{t("brandCommon.noAccount")}</span>;
        return accounts.map((a) => (
          <div key={a.platform}>
            {format.number(a.followers)} <span className="text-xs text-base-content/70">{t(platformKey[a.platform])}</span>
          </div>
        ));
      },
    },
    {
      id: "engagement",
      header: t("brandApplicants.colEngagement"),
      numeric: true,
      cell: ({ creator }) => (creator.primary ? <bdi>{format.percent(creator.primary.engagementRate)}</bdi> : none),
    },
    { id: "views", header: t("brandApplicants.colViews"), numeric: true, cell: ({ creator }) => (creator.primary ? format.number(creator.primary.avgViews) : none) },
    {
      id: "price",
      header: t("brandApplicants.colPrice"),
      numeric: true,
      cell: (row) => {
        const isSelected = selected?.application.id === row.application.id;
        return (
          <div className="flex flex-col items-start gap-0.5">
            {row.application.proposedPrice !== null ? <Money amount={row.application.proposedPrice} /> : none}
            <button
              type="button"
              className={cn("btn -ms-2 px-2 btn-ghost btn-sm min-h-9 font-medium", isSelected ? "text-primary" : "text-base-content/70")}
              aria-pressed={isSelected}
              aria-label={t("brandApplicants.readPitchOf", { name: nameOf(row) })}
              onClick={() => setSelectedId(row.application.id)}
            >
              {t("brandApplicants.readPitch")}
            </button>
          </div>
        );
      },
    },
    {
      id: "updated",
      header: t("brandApplicants.colUpdated"),
      className: "whitespace-nowrap",
      cell: ({ creator }) => {
        const age = creator.primary?.ageDays;
        if (age === null || age === undefined) return none;
        return creator.primary?.stale ? <span className="badge badge-warning badge-soft whitespace-nowrap">{format.ago(age)}</span> : format.ago(age);
      },
    },
    {
      id: "decision",
      header: t("brandApplicants.colDecision"),
      className: "min-w-44",
      cell: (row) => {
        const { application } = row;
        const busy = decide.pending;
        const spinner = acting === application.id && <span className="loading loading-spinner loading-xs" aria-hidden="true" />;
        if (application.state === "accepted") {
          return (
            <div className="flex flex-wrap items-center gap-2">
              <StatusBadge kind="application" state="accepted" />
              {application.dealId ? (
                <Link href={routes.deal(locale, application.dealId)} className="btn btn-outline btn-sm min-h-9">
                  {t("brandApplicants.openDeal")}
                </Link>
              ) : (
                <span className="basis-full text-sm whitespace-normal text-base-content/70">{t("brandApplicants.dealSoon")}</span>
              )}
            </div>
          );
        }
        if (application.state === "invited") {
          return (
            <div className="flex flex-wrap items-center gap-2">
              <StatusBadge kind="application" state="invited" />
              <span className="text-sm text-base-content/70">{t("brandApplicants.invitedOn", { date: format.day(application.createdAt) })}</span>
            </div>
          );
        }
        if (application.state !== "applied" && application.state !== "shortlisted") {
          return (
            <div className="flex flex-wrap items-center gap-2">
              <StatusBadge kind="application" state={application.state} />
              {application.decidedAt && <span className="text-sm text-base-content/70">{format.day(application.decidedAt)}</span>}
            </div>
          );
        }
        if (!canDecide) return <StatusBadge kind="application" state={application.state} />;
        return (
          <div className="flex flex-wrap items-center gap-1.5">
            <button
              type="button"
              className="btn btn-primary btn-sm min-h-9"
              disabled={busy || row.unavailable}
              title={row.unavailable ? t("brandApplicants.unavailableHint") : undefined}
              onClick={() => run("accept", row)}
            >
              {spinner}
              {t("brandApplicants.accept")}
            </button>
            {application.state === "shortlisted" ? (
              <>
                <StatusBadge kind="application" state="shortlisted" />
                <button
                  type="button"
                  className="btn btn-ghost btn-sm min-h-9"
                  disabled={busy}
                  aria-label={t("brandApplicants.unshortlistOf", { name: nameOf(row) })}
                  onClick={() => run("unshortlist", row)}
                >
                  {t("brandApplicants.unshortlist")}
                </button>
              </>
            ) : (
              <button type="button" className="btn btn-outline btn-sm min-h-9" disabled={busy} onClick={() => run("shortlist", row)}>
                {t("brandApplicants.shortlist")}
              </button>
            )}
            <button type="button" className="btn btn-ghost btn-sm min-h-9" disabled={busy} onClick={() => setRejecting(row)}>
              {t("brandApplicants.reject")}
            </button>
          </div>
        );
      },
    },
  ];

  const doneText: Record<Decision, I18nKey> = {
    shortlist: "brandApplicants.doneShortlist",
    unshortlist: "brandApplicants.doneUnshortlist",
    reject: "brandApplicants.doneReject",
    accept: "brandApplicants.doneAccept",
  };
  const emptyTitle: Record<ApplicantTab, I18nKey> = {
    applicants: "brandApplicants.emptyApplicants",
    shortlist: "brandApplicants.emptyShortlist",
    invited: "brandApplicants.emptyInvited",
    rejected: "brandApplicants.emptyRejected",
  };
  const emptyBody: Record<ApplicantTab, I18nKey> = {
    applicants: "brandApplicants.emptyApplicantsBody",
    shortlist: "brandApplicants.emptyShortlistBody",
    invited: "brandApplicants.emptyInvitedBody",
    rejected: "brandApplicants.emptyRejectedBody",
  };
  // Applications are not on the API yet: say so plainly instead of offering a search over nothing.
  if (error?.code === "not_implemented") {
    return (
      <div role="status" className="alert alert-info alert-soft text-sm">
        {tError("not_implemented")}
      </div>
    );
  }

  const filtered = text.trim() !== "" || platform !== "";
  const selectedPitch = selected ? textOf(selected.application, "pitch", locale) : "";

  return (
    <>
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div className="flex flex-wrap items-center gap-3">
          <label className="input h-11 w-full sm:w-64">
            <SearchIcon className="flex-none text-base-content/50" />
            <input
              type="search"
              placeholder={t("brandApplicants.search")}
              aria-label={t("brandApplicants.search")}
              value={text}
              onChange={(event) => {
                setText(event.target.value);
                setPage(1);
              }}
            />
          </label>
          {hasCreatorStats && (
            <select
              className="select h-11 w-auto"
              aria-label={t("brandApplicants.platform")}
              value={platform}
              onChange={(event) => {
                setPlatform(event.target.value as Platform | "");
                setPage(1);
              }}
            >
              <option value="">{t("brandApplicants.allPlatforms")}</option>
              {campaign.platforms.map((p) => (
                <option key={p} value={p}>
                  {t(platformKey[p])}
                </option>
              ))}
            </select>
          )}
        </div>
        <label className="flex items-center gap-2 text-sm">
          {t("brandCommon.sortBy")}
          <select
            className="select h-11 w-auto"
            value={sort}
            onChange={(event) => {
              setSort(event.target.value as ApplicantSort);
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
      </div>

      <ErrorAlert error={error} onRetry={reload} />
      <ErrorAlert error={rejecting ? null : decide.error} />
      {done && <SuccessAlert>{t(doneText[done.kind], { name: done.name })}</SuccessAlert>}
      {!data && loading && <LoadingBlocks rows={2} />}

      {data && (
        <>
          <DataTable
            columns={columns}
            rows={rows}
            rowKey={(row) => row.application.id}
            selectedRowId={selected?.application.id}
            onRowClick={(row) => setSelectedId(row.application.id)}
            caption={t("brandApplicants.tableCaption")}
            empty={
              <EmptyState
                title={filtered ? t("brandApplicants.emptyFiltered") : t(emptyTitle[tab])}
                description={filtered ? t(hasCreatorStats ? "brandApplicants.emptyFilteredBody" : "brandApplicants.emptyFilteredBodyNoStats") : t(emptyBody[tab])}
                action={
                  !filtered && campaign.state === "open" && (tab === "invited" || tab === "applicants") ? (
                    <Link href={`${routes.creators(locale)}?campaign=${encodeURIComponent(campaign.id)}`} className="btn btn-outline min-h-11">
                      {t("brandApplicants.invite")}
                    </Link>
                  ) : undefined
                }
              />
            }
          />
        </>
      )}

      {data && selected && (
        <Card className="gap-2 p-5" aria-live="polite">
          <h3 className="font-semibold">{t("brandApplicants.pitchOf", { name: nameOf(selected) })}</h3>
          {selectedPitch ? (
            <p className="whitespace-pre-line text-base-content/80">{selectedPitch}</p>
          ) : (
            <p className="text-base-content/70">{selected.application.state === "invited" ? t("brandApplicants.pitchInvited") : t("brandApplicants.pitchEmpty")}</p>
          )}
          <p className="text-sm text-base-content/70">
            {selected.application.proposedPrice !== null && (
              <>
                {t("brandApplicants.colPrice")}: <Money amount={selected.application.proposedPrice} /> ·{" "}
              </>
            )}
            {t(selected.application.origin === "invitation" ? "brandApplicants.invitedOn" : "brandApplicants.appliedOn", {
              date: format.fullDay(selected.application.createdAt),
            })}
          </p>
          <p className="text-sm text-base-content/70">{t("brandApplicants.pitchHint")}</p>
        </Card>
      )}

      {data && data.total > 0 && (
        <div className="flex flex-wrap items-center justify-between gap-3">
          <span className="text-sm text-base-content/70">
            {t(hasCreatorStats ? "brandApplicants.showing" : "brandApplicants.showingNoStats", { shown: format.number(rows.length), total: format.number(data.total) })}
          </span>
          <Pagination page={data.page} pageCount={data.pageCount} onPageChange={setPage} />
        </div>
      )}

      <ConfirmDialog
        open={rejecting !== null}
        title={rejecting ? t("brandApplicants.rejectTitle", { name: nameOf(rejecting) }) : ""}
        body={t("brandApplicants.rejectBody")}
        confirmLabel={t("brandApplicants.reject")}
        danger
        pending={decide.pending}
        error={decide.error}
        onConfirm={() => rejecting && run("reject", rejecting)}
        onClose={() => {
          setRejecting(null);
          decide.clearError();
        }}
      />
    </>
  );
}
