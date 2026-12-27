"use client";

import { useId, useState } from "react";
import { CampaignBrief } from "@/components/brand/CampaignBrief";
import { PageContainer } from "@/components/layout/PageContainer";
import { PageHeader } from "@/components/layout/PageHeader";
import { useFormat } from "@/components/reports/format";
import { StatusBadge } from "@/components/shared/StatusBadge";
import { Button } from "@/components/ui/button";
import { Card } from "@/components/ui/card";
import { useI18n } from "@/i18n/I18nProvider";
import { getDataSource, textOf } from "@/lib/data";
import { useAction, useData } from "@/lib/data/hooks";
import { routes } from "@/lib/routes";
import { ErrorAlert, SuccessAlert, TableSkeleton } from "./adminBits";
import { HistoryPanel } from "./HistoryPanel";

/** A campaign as an admin reads it (/campaigns/[id] for an admin): the brief, its history, and closing it with a note (FR-09). */
export function AdminCampaign({ campaignId }: { campaignId: string }) {
  const { t, locale } = useI18n();
  const format = useFormat();
  const ds = getDataSource();
  const detail = useData(`admin-campaign:${campaignId}`, () => ds.campaigns.get(campaignId), [campaignId]);
  const noteId = useId();
  const [note, setNote] = useState("");
  const [noteMissing, setNoteMissing] = useState(false);
  const [changes, setChanges] = useState(0);
  const close = useAction((text: string) => ds.admin.closeCampaign(campaignId, text));
  const crumbs = (last: string) => [{ label: t("pages.adminDeals"), href: routes.adminDeals(locale) }, { label: last }];

  if (!detail.data) {
    return (
      <PageContainer>
        <PageHeader title={t("adminCampaign.title")} breadcrumbs={crumbs(t("adminCampaign.title"))} />
        {detail.error ? <ErrorAlert error={detail.error} /> : <TableSkeleton />}
      </PageContainer>
    );
  }

  const { campaign, brand, counts } = detail.data;
  const title = textOf(campaign, "title", locale);
  const facts = [t("adminCampaign.byBrand", { brand: textOf(brand, "name", locale) })];
  if (counts) facts.push(t("adminCampaign.counts", { applicants: format.number(counts.applicants), deals: format.number(counts.deals) }));
  if (campaign.closedAt) facts.push(t("adminCampaign.closedOn", { date: format.dayYear(campaign.closedAt) }));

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
        description={<bdi>{facts.join(" · ")}</bdi>}
      />

      {changes > 0 && <SuccessAlert>{t("adminCampaign.closed")}</SuccessAlert>}
      {campaign.closingNote && (
        <div role="note" className="alert alert-soft text-sm">
          <span>
            <span className="text-base-content/70">{t("adminCampaign.closingNote")}</span> <bdi dir="auto">{campaign.closingNote}</bdi>
          </span>
        </div>
      )}

      <div className="grid items-start gap-6 lg:grid-cols-[minmax(0,1fr)_22rem]">
        <CampaignBrief detail={detail.data} />
        <div className="flex flex-col gap-4">
          <Card>
            <form
              className="flex flex-col gap-3.5"
              onSubmit={async (event) => {
                event.preventDefault();
                if (!note.trim()) return setNoteMissing(true);
                if (await close.run(note.trim())) {
                  setNote("");
                  setChanges((n) => n + 1);
                  await detail.reload();
                }
              }}
            >
              <h2 className="text-lg font-semibold">{t("adminCampaign.closeTitle")}</h2>
              {campaign.state === "open" ? (
                <>
                  <p className="text-sm text-base-content/70">{t("adminCampaign.closeText")}</p>
                  <div className="flex flex-col gap-1.5">
                    <label htmlFor={noteId} className="text-sm font-medium">
                      {t("adminCampaign.noteLabel")}
                    </label>
                    <textarea
                      id={noteId}
                      className="textarea w-full aria-invalid:textarea-error"
                      rows={3}
                      maxLength={1000}
                      placeholder={t("adminCampaign.notePlaceholder")}
                      value={note}
                      aria-required="true"
                      aria-invalid={noteMissing}
                      onChange={(event) => {
                        setNote(event.target.value);
                        setNoteMissing(false);
                      }}
                    />
                    {noteMissing && (
                      <p role="alert" className="text-sm text-error">
                        {t("adminCampaign.noteRequired")}
                      </p>
                    )}
                  </div>
                  {close.error && <ErrorAlert error={close.error} />}
                  <Button type="submit" variant="danger" className="self-start" disabled={close.pending}>
                    {t("adminCampaign.close")}
                  </Button>
                </>
              ) : (
                <p className="text-sm text-base-content/70">{t("adminCampaign.notOpen")}</p>
              )}
            </form>
          </Card>
          <HistoryPanel subject="campaign" id={campaignId} refresh={changes} />
        </div>
      </div>
    </PageContainer>
  );
}
