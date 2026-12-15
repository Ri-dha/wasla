"use client";

import Link from "next/link";
import { useState } from "react";
import { CheckIcon } from "@/components/shared/icons";
import { Button } from "@/components/ui/button";
import { useI18n } from "@/i18n/I18nProvider";
import { getDataSource, textOf } from "@/lib/data";
import { useAction, useData } from "@/lib/data/hooks";
import { routes } from "@/lib/routes";
import { ErrorAlert, useFormat, useModal } from "./shared";

export interface InviteToCampaignDialogProps {
  creatorId: string;
  open: boolean;
  onClose: () => void;
  onInvited?: () => void;
}

/**
 * Lets the signed-in brand invite one creator to one of its open campaigns. A daisyUI modal on a
 * native `<dialog>`: render it once and switch `open`.
 */
export function InviteToCampaignDialog({ creatorId, open, onClose, onInvited }: InviteToCampaignDialogProps) {
  const { t } = useI18n();
  const ref = useModal(open);
  return (
    <dialog ref={ref} className="modal" onClose={onClose}>
      <div className="modal-box">{open && <InviteBody key={creatorId} creatorId={creatorId} onClose={onClose} onInvited={onInvited} />}</div>
      <form method="dialog" className="modal-backdrop">
        <button type="submit">{t("brandCommon.close")}</button>
      </form>
    </dialog>
  );
}

function InviteBody({ creatorId, onClose, onInvited }: Omit<InviteToCampaignDialogProps, "open">) {
  const { t, locale } = useI18n();
  const format = useFormat();
  const ds = getDataSource();
  const { data, loading, error, reload } = useData(`brand:invite:${creatorId}`, async () => {
    const [campaigns, creator] = await Promise.all([ds.campaigns.listMine("open"), ds.profiles.getCreator(creatorId)]);
    return { campaigns: campaigns.rows.map((row) => row.campaign), creator };
  });
  const [chosen, setChosen] = useState<string | null>(null);
  const [sentTo, setSentTo] = useState<string | null>(null);
  const invite = useAction((campaignId: string) => ds.applications.invite(campaignId, creatorId));

  const name = data ? textOf(data.creator.profile, "displayName", locale) : "";
  // Every campaign where this creator already has an invitation or application, however it ended: `invite` refuses those.
  const taken = new Set(data?.creator.viewer?.unavailableCampaignIds ?? []);
  const free = data?.campaigns.filter((campaign) => !taken.has(campaign.id)) ?? [];
  // A campaign named in the address (?campaign=...), as when arriving from that campaign's page, is offered first.
  const wanted = typeof window === "undefined" ? null : new URLSearchParams(window.location.search).get("campaign");
  const choice = chosen ?? free.find((campaign) => campaign.id === wanted)?.id ?? free[0]?.id ?? null;

  const send = async () => {
    if (!choice || !data) return;
    const result = await invite.run(choice);
    if (!result) return;
    const campaign = data.campaigns.find((c) => c.id === choice);
    setSentTo(campaign ? textOf(campaign, "title", locale) : "");
    onInvited?.();
  };

  if (sentTo !== null) {
    return (
      <>
        <div className="flex items-start gap-3">
          <span aria-hidden="true" className="flex size-11 flex-none items-center justify-center rounded-full bg-success/10 text-success">
            <CheckIcon />
          </span>
          <div role="status">
            <h2 className="text-lg font-semibold">{t("brandSearch.inviteSentTitle")}</h2>
            <p className="pt-1 text-base-content/70">{t("brandSearch.inviteSentBody", { name, campaign: sentTo })}</p>
          </div>
        </div>
        <div className="modal-action">
          <Button onClick={onClose}>{t("brandSearch.inviteDone")}</Button>
        </div>
      </>
    );
  }

  return (
    <>
      <h2 className="text-lg font-semibold">{name ? t("brandSearch.inviteTitleFor", { name }) : t("brandSearch.invite")}</h2>
      {!data && loading && <div className="mt-4 skeleton h-24 w-full" role="status" aria-label={t("common.loading")} />}
      <ErrorAlert error={error} onRetry={reload} className="mt-4" />
      {data && data.campaigns.length === 0 && (
        <div className="pt-3">
          <p className="text-base-content/70">{t("brandSearch.inviteNoCampaigns")}</p>
          <Link href={routes.campaignNew(locale)} className="btn btn-outline mt-4 min-h-11">
            {t("brandCommon.newCampaign")}
          </Link>
        </div>
      )}
      {data && data.campaigns.length > 0 && (
        <fieldset className="pt-3">
          <legend className="pb-2 text-base-content/70">{free.length ? t("brandSearch.inviteChoose") : t("brandSearch.inviteAllTaken", { name })}</legend>
          <div className="flex flex-col gap-2">
            {data.campaigns.map((campaign) => {
              const used = taken.has(campaign.id);
              return (
                <label
                  key={campaign.id}
                  className={`flex min-h-11 items-center gap-3 rounded-box border border-base-300 px-3 py-2 ${used ? "opacity-60" : "cursor-pointer"}`}
                >
                  <input
                    type="radio"
                    name="invite-campaign"
                    className="radio radio-primary"
                    checked={choice === campaign.id}
                    disabled={used}
                    onChange={() => setChosen(campaign.id)}
                  />
                  <span className="min-w-0">
                    <span className="block font-medium">{textOf(campaign, "title", locale)}</span>
                    <span className="block text-sm text-base-content/70">
                      {used
                        ? t("brandSearch.inviteAlready")
                        : campaign.applicationDeadline
                          ? t("brandSearch.inviteCloses", { date: format.day(campaign.applicationDeadline) })
                          : ""}
                    </span>
                  </span>
                </label>
              );
            })}
          </div>
        </fieldset>
      )}
      <ErrorAlert error={invite.error} className="mt-4" />
      <div className="modal-action">
        <Button variant="ghost" onClick={onClose} disabled={invite.pending}>
          {t("brandCommon.cancel")}
        </Button>
        <Button onClick={send} disabled={!choice || invite.pending}>
          {invite.pending && <span className="loading loading-spinner loading-sm" aria-hidden="true" />}
          {t("brandSearch.inviteSend")}
        </Button>
      </div>
    </>
  );
}
