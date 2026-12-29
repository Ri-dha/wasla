"use client";

import { useId } from "react";
import { Button } from "@/components/ui/button";
import { Card } from "@/components/ui/card";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { useI18n } from "@/i18n/I18nProvider";
import type { Platform, ReferenceLists } from "@/lib/data";
import { digitsOf, groupDigits, platformKey, PLATFORMS, useFormat } from "./shared";

export interface Filters {
  platform: Platform | "";
  followersMin: string;
  followersMax: string;
  /** Percent; 0 means any. */
  engagementMin: number;
  nicheId: string;
  country: string;
  languageId: string;
  priceMax: string;
}

export const NO_FILTERS: Filters = { platform: "", followersMin: "", followersMax: "", engagementMin: 0, nicheId: "", country: "", languageId: "", priceMax: "" };

/** The filter panel of creator search. Filters apply as they change; the button jumps to the results. */
export function SearchFilters({
  withStats,
  filters,
  lists,
  total,
  onChange,
  onShow,
}: {
  /** Show the platform, follower and engagement filters: a platform can be connected. */
  withStats: boolean;
  filters: Filters;
  lists: ReferenceLists | undefined;
  total: number | undefined;
  onChange: (next: Filters) => void;
  onShow: () => void;
}) {
  const { t, locale } = useI18n();
  const format = useFormat();
  const id = useId();
  const set = <K extends keyof Filters>(key: K, value: Filters[K]) => onChange({ ...filters, [key]: value });
  const isClear = JSON.stringify(filters) === JSON.stringify(NO_FILTERS);

  return (
    <Card className="gap-4 p-5">
      <div className="flex items-center justify-between gap-3">
        <h2 className="text-xl font-semibold">{t("brandSearch.filters")}</h2>
        <Button variant="ghost" size="sm" onClick={() => onChange(NO_FILTERS)} disabled={isClear}>
          {t("brandSearch.clear")}
        </Button>
      </div>

      {withStats && (
        <>
          <div className="flex flex-col gap-1.5">
            <Label htmlFor={`${id}-platform`}>{t("brandSearch.platform")}</Label>
            <select id={`${id}-platform`} className="select h-11 w-full" value={filters.platform} onChange={(event) => set("platform", event.target.value as Platform | "")}>
              <option value="">{t("brandSearch.anyPlatform")}</option>
              {PLATFORMS.map((platform) => (
                <option key={platform} value={platform}>
                  {t(platformKey[platform])}
                </option>
              ))}
            </select>
          </div>

          <fieldset className="flex flex-col gap-1.5">
            <legend className="mb-1.5 text-sm font-medium">{t("brandSearch.followers")}</legend>
            <div className="flex items-center gap-2">
              <Input
                dir="ltr"
                inputMode="numeric"
                autoComplete="off"
                className="tabular-nums"
                aria-label={t("brandSearch.followersFrom")}
                placeholder="0"
                value={filters.followersMin}
                onChange={(event) => set("followersMin", groupDigits(digitsOf(event.target.value)))}
              />
              <span>{t("brandSearch.to")}</span>
              <Input
                dir="ltr"
                inputMode="numeric"
                autoComplete="off"
                className="tabular-nums"
                aria-label={t("brandSearch.followersTo")}
                value={filters.followersMax}
                onChange={(event) => set("followersMax", groupDigits(digitsOf(event.target.value)))}
              />
            </div>
          </fieldset>

          <div className="flex flex-col gap-1.5">
            <Label htmlFor={`${id}-engagement`}>{t("brandSearch.engagementMin")}</Label>
            <input
              id={`${id}-engagement`}
              type="range"
              min={0}
              max={15}
              step={1}
              className="range w-full range-primary range-sm"
              value={filters.engagementMin}
              aria-describedby={`${id}-engagement-value`}
              onChange={(event) => set("engagementMin", Number(event.target.value))}
            />
            <p id={`${id}-engagement-value`} className="text-sm text-base-content/70">
              {filters.engagementMin > 0 ? t("brandSearch.engagementOrMore", { rate: format.percent(filters.engagementMin) }) : t("brandSearch.engagementAny")}
            </p>
          </div>
        </>
      )}

      <div className="flex flex-col gap-1.5">
        <Label htmlFor={`${id}-niche`}>{t("brandSearch.niche")}</Label>
        <select id={`${id}-niche`} className="select h-11 w-full" value={filters.nicheId} onChange={(event) => set("nicheId", event.target.value)}>
          <option value="">{t("brandSearch.anyNiche")}</option>
          {lists?.niches.map((item) => (
            <option key={item.id} value={item.id}>
              {item.label[locale]}
            </option>
          ))}
        </select>
      </div>

      <div className="flex flex-col gap-1.5">
        <Label htmlFor={`${id}-country`}>{t("brandSearch.country")}</Label>
        <select id={`${id}-country`} className="select h-11 w-full" value={filters.country} onChange={(event) => set("country", event.target.value)}>
          <option value="">{t("brandSearch.anyCountry")}</option>
          {lists?.countries
            .filter((item) => item.id !== "other")
            .map((item) => (
              <option key={item.id} value={item.id}>
                {item.label[locale]}
              </option>
            ))}
        </select>
      </div>

      <div className="flex flex-col gap-1.5">
        <Label htmlFor={`${id}-language`}>{t("brandSearch.language")}</Label>
        <select id={`${id}-language`} className="select h-11 w-full" value={filters.languageId} onChange={(event) => set("languageId", event.target.value)}>
          <option value="">{t("brandSearch.anyLanguage")}</option>
          {lists?.languages.map((item) => (
            <option key={item.id} value={item.id}>
              {item.label[locale]}
            </option>
          ))}
        </select>
      </div>

      <div className="flex flex-col gap-1.5">
        <Label htmlFor={`${id}-price`}>{t("brandSearch.priceMax")}</Label>
        <Input
          id={`${id}-price`}
          dir="ltr"
          inputMode="numeric"
          autoComplete="off"
          className="tabular-nums"
          value={filters.priceMax}
          onChange={(event) => set("priceMax", groupDigits(digitsOf(event.target.value)))}
        />
      </div>

      <Button onClick={onShow}>
        {total === undefined
          ? t("brandSearch.show")
          : total === 1
            ? t("brandSearch.showOne")
            : t("brandSearch.showCount", { count: format.number(total) })}
      </Button>
    </Card>
  );
}
