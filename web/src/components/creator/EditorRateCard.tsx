"use client";

import { useState } from "react";
import { EmptyState } from "@/components/layout/EmptyState";
import { DataTable } from "@/components/shared/DataTable";
import { Button } from "@/components/ui/button";
import { Card } from "@/components/ui/card";
import { useI18n } from "@/i18n/I18nProvider";
import { getDataSource, type DeliverableType, type Platform, type RateCard } from "@/lib/data";
import { useAction, useData } from "@/lib/data/hooks";
import { AmountInput, ErrorNotice, FORMATS, LoadingBlocks, Notice, PLATFORMS, formatKey, platformKey } from "./common";

interface Draft {
  platform: Platform;
  format: DeliverableType;
  price: number | null;
}
type Row = { key: string; rate: RateCard | null };
type Problem = "duplicate" | "price" | null;

/** The rate card editor: one row per platform and format, prices in whole dinars. Rows save as you change them. */
export function EditorRateCard({ onChanged }: { onChanged: () => Promise<void> }) {
  const { t } = useI18n();
  const ds = getDataSource();
  const rates = useData("my-rate-cards", () => ds.profiles.listRateCards(), []);
  /** Prices being typed, by rate id, until they are saved on blur. */
  const [typed, setTyped] = useState<Record<string, number | null>>({});
  const [draft, setDraft] = useState<Draft | null>(null);
  const [problem, setProblem] = useState<Problem>(null);
  const [notice, setNotice] = useState<"saved" | "added" | "removed" | null>(null);

  const list = rates.data ?? [];
  const taken = (platform: Platform, format: DeliverableType, exceptId?: string) =>
    list.some((r) => r.id !== exceptId && r.platform === platform && r.format === format);
  const freeCombos = PLATFORMS.flatMap((platform) => FORMATS[platform].filter((format) => !taken(platform, format)).map((format) => ({ platform, format })));

  const change = useAction(async (work: () => Promise<unknown>, done: "saved" | "added" | "removed") => {
    await work();
    await Promise.all([rates.reload(), onChanged()]);
    setNotice(done);
    return true;
  });
  const start = () => {
    setNotice(null);
    setProblem(null);
    change.clearError();
  };

  const update = (rate: RateCard, next: { platform?: Platform; format?: DeliverableType; price?: number | null }) => {
    start();
    const platform = next.platform ?? rate.platform;
    // A platform change keeps the format when that platform has it, else takes its first free one.
    const format =
      next.format ?? (FORMATS[platform].includes(rate.format) && !taken(platform, rate.format, rate.id) ? rate.format : FORMATS[platform].find((f) => !taken(platform, f, rate.id)));
    const price = next.price === undefined ? rate.price : next.price;
    if (!format || taken(platform, format, rate.id)) return setProblem("duplicate");
    if (!price || price <= 0) return setProblem("price");
    if (platform === rate.platform && format === rate.format && price === rate.price) return;
    void change.run(() => ds.profiles.updateRateCard(rate.id, { platform, format, price }), "saved");
  };

  const commitPrice = (rate: RateCard) => {
    if (!(rate.id in typed)) return;
    const price = typed[rate.id];
    setTyped((current) => {
      const rest = { ...current };
      delete rest[rate.id];
      return rest;
    });
    update(rate, { price });
  };

  const addDraft = async () => {
    if (!draft) return;
    start();
    if (taken(draft.platform, draft.format)) return setProblem("duplicate");
    if (!draft.price || draft.price <= 0) return setProblem("price");
    const { platform, format, price } = draft;
    const ok = await change.run(() => ds.profiles.addRateCard({ platform, format, price }), "added");
    if (ok) setDraft(null);
  };

  const rows: Row[] = [...list.map((rate) => ({ key: rate.id, rate })), ...(draft ? [{ key: "draft", rate: null }] : [])];
  const duplicate = change.error?.code === "validation" && change.error.details.field === "format";

  return (
    <Card className="gap-4 p-5 sm:p-7">
      <div className="flex flex-wrap items-start justify-between gap-3">
        <div>
          <h2 className="text-xl font-semibold">{t("creatorEdit.rateTitle")}</h2>
          <p className="text-sm text-base-content/70">{t("creatorEdit.rateIntro")}</p>
        </div>
        <Button
          variant="outline"
          size="sm"
          disabled={draft !== null || freeCombos.length === 0 || !rates.data}
          onClick={() => {
            start();
            setDraft({ ...freeCombos[0], price: null });
          }}
        >
          <span aria-hidden="true">+</span>
          {t("creatorEdit.rateAdd")}
        </Button>
      </div>

      {!rates.data ? (
        rates.loading ? (
          <LoadingBlocks rows={1} />
        ) : (
          <ErrorNotice error={rates.error} />
        )
      ) : (
        <DataTable<Row>
          caption={t("creatorEdit.rateTitle")}
          rows={rows}
          rowKey={(row) => row.key}
          empty={<EmptyState title={t("creatorEdit.rateEmptyTitle")} description={t("creatorEdit.rateEmptyBody")} />}
          columns={[
            {
              id: "platform",
              header: t("creatorCommon.platform"),
              cell: ({ rate }) => (
                <select
                  className="select h-11 min-w-32 select-sm"
                  aria-label={t("creatorCommon.platform")}
                  value={rate ? rate.platform : draft!.platform}
                  disabled={change.pending}
                  onChange={(event) => {
                    const platform = event.target.value as Platform;
                    if (rate) update(rate, { platform });
                    else setDraft({ ...draft!, platform, format: FORMATS[platform].find((f) => !taken(platform, f)) ?? FORMATS[platform][0] });
                  }}
                >
                  {PLATFORMS.map((platform) => (
                    <option key={platform} value={platform}>
                      {t(platformKey(platform))}
                    </option>
                  ))}
                </select>
              ),
            },
            {
              id: "format",
              header: t("creatorCommon.format"),
              cell: ({ rate }) => (
                <div className="flex flex-col gap-1">
                  <select
                    className="select h-11 min-w-28 select-sm"
                    aria-label={t("creatorCommon.format")}
                    value={rate ? rate.format : draft!.format}
                    disabled={change.pending}
                    onChange={(event) => {
                      const format = event.target.value as DeliverableType;
                      if (rate) update(rate, { format });
                      else setDraft({ ...draft!, format });
                    }}
                  >
                    {FORMATS[rate ? rate.platform : draft!.platform].map((format) => (
                      <option key={format} value={format}>
                        {t(formatKey(format))}
                      </option>
                    ))}
                  </select>
                  {rate && rate.quantity > 1 && <span className="text-xs text-base-content/70">{t("creatorEdit.rateSetOf", { count: rate.quantity })}</span>}
                </div>
              ),
            },
            {
              id: "price",
              header: t("creatorEdit.ratePrice"),
              cell: ({ rate }) =>
                rate ? (
                  <AmountInput
                    className="min-w-32 input-sm"
                    aria-label={t("creatorEdit.ratePrice")}
                    value={rate.id in typed ? typed[rate.id] : rate.price}
                    onChange={(price) => setTyped((current) => ({ ...current, [rate.id]: price }))}
                    onBlur={() => commitPrice(rate)}
                    onKeyDown={(event) => event.key === "Enter" && event.currentTarget.blur()}
                  />
                ) : (
                  <AmountInput
                    className="min-w-32 input-sm"
                    aria-label={t("creatorEdit.ratePrice")}
                    value={draft!.price}
                    onChange={(price) => setDraft({ ...draft!, price })}
                    onKeyDown={(event) => event.key === "Enter" && void addDraft()}
                  />
                ),
            },
            {
              id: "action",
              header: <span className="sr-only">{t("creatorEdit.rateActions")}</span>,
              cell: ({ rate }) =>
                rate ? (
                  <Button
                    variant="ghost"
                    size="sm"
                    disabled={change.pending}
                    onClick={() => {
                      start();
                      void change.run(() => ds.profiles.removeRateCard(rate.id), "removed");
                    }}
                  >
                    {t("creatorEdit.rateRemove")}
                  </Button>
                ) : (
                  <div className="flex gap-2">
                    <Button size="sm" disabled={change.pending} onClick={() => void addDraft()}>
                      {t("creatorEdit.rateSaveNew")}
                    </Button>
                    <Button
                      variant="ghost"
                      size="sm"
                      onClick={() => {
                        start();
                        setDraft(null);
                      }}
                    >
                      {t("creatorCommon.cancel")}
                    </Button>
                  </div>
                ),
            },
          ]}
        />
      )}

      <div aria-live="polite" className="flex flex-col gap-2 empty:hidden">
        {(problem === "duplicate" || duplicate) && <Notice tone="error">{t("creatorEdit.rateDuplicate")}</Notice>}
        {problem === "price" && <Notice tone="error">{t("creatorEdit.ratePriceRequired")}</Notice>}
        {change.error && !duplicate && <ErrorNotice error={change.error} />}
        {notice && <Notice>{t(`creatorEdit.rate_${notice}`)}</Notice>}
      </div>
      {rates.data && freeCombos.length === 0 && <p className="text-sm text-base-content/70">{t("creatorEdit.rateAllSet")}</p>}
    </Card>
  );
}
