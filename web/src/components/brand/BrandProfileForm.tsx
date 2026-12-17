"use client";

import { useId, useState, type FormEvent } from "react";
import { PageContainer } from "@/components/layout/PageContainer";
import { PageHeader } from "@/components/layout/PageHeader";
import { Button } from "@/components/ui/button";
import { Card } from "@/components/ui/card";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { useI18n } from "@/i18n/I18nProvider";
import { useAuth } from "@/lib/auth/AuthProvider";
import { getDataSource, type BrandProfile, type BrandProfileInput } from "@/lib/data";
import { useAction, useData } from "@/lib/data/hooks";
import { DocumentStatusCard } from "./DocumentStatusCard";
import { Avatar, ErrorAlert, LoadingBlocks, SuccessAlert, useFormat, useReference } from "./shared";

const LOGO_TYPES = ["image/png", "image/jpeg"];
const MAX_LOGO_BYTES = 2 * 1024 * 1024;
const MAX_ABOUT = 600;

const inputOf = (brand: BrandProfile): BrandProfileInput => ({
  name: brand.name,
  logo: brand.logo,
  website: brand.website,
  industryId: brand.industryId,
  country: brand.country,
  cityId: brand.cityId,
  description: brand.description,
});

/** The brand's own profile (/profile for a brand). */
export function BrandProfileForm() {
  const { t } = useI18n();
  const { data, loading, error, reload } = useData("brand:profile", () => getDataSource().profiles.getBrand());
  return (
    <PageContainer narrow>
      <PageHeader title={t("pages.brandProfile")} description={t("brandProfile.subtitle")} />
      {data ? <ProfileForm key={data.id} brand={data} /> : loading ? <LoadingBlocks /> : <ErrorAlert error={error} onRetry={reload} />}
      <DocumentStatusCard />
    </PageContainer>
  );
}

function ProfileForm({ brand }: { brand: BrandProfile }) {
  const { t } = useI18n();
  const format = useFormat();
  const ds = getDataSource();
  const reference = useReference();
  const { reloadUser } = useAuth();
  const id = useId();
  const [saved, setSaved] = useState<BrandProfileInput>(() => inputOf(brand));
  const [form, setForm] = useState<BrandProfileInput>(saved);
  const [logoProblem, setLogoProblem] = useState<string | null>(null);
  const [logoKey, setLogoKey] = useState(0);
  const [done, setDone] = useState(false);
  const upload = useAction((file: File) => ds.files.upload(file, file.name, "LOGO"));
  const save = useAction((input: BrandProfileInput) => ds.profiles.updateBrand(input));

  const set = <K extends keyof BrandProfileInput>(key: K, value: BrandProfileInput[K]) => {
    setDone(false);
    setForm((current) => ({ ...current, [key]: value }));
  };

  const chooseLogo = async (file: File | null) => {
    setLogoProblem(null);
    upload.clearError();
    if (!file) return;
    if (!LOGO_TYPES.includes(file.type)) return setLogoProblem(t("brandProfile.logoTypeError"));
    if (file.size > MAX_LOGO_BYTES) return setLogoProblem(t("brandProfile.logoSizeError"));
    const ref = await upload.run(file);
    if (ref) set("logo", ref);
  };

  const field = save.error?.code === "validation" ? save.error.details.field : undefined;
  const listField = field === "industryId" || field === "country" || field === "cityId";
  const nameMissing = form.name.trim() === "";
  const tooLong = form.description.length > MAX_ABOUT;

  const submit = async (event: FormEvent) => {
    event.preventDefault();
    if (nameMissing || tooLong) return;
    const result = await save.run(form);
    if (!result) return;
    const next = inputOf(result);
    setSaved(next);
    setForm(next);
    setDone(true);
    void reloadUser();
  };

  const cancel = () => {
    setForm(saved);
    setDone(false);
    setLogoProblem(null);
    setLogoKey((key) => key + 1);
    save.clearError();
  };

  const countries = reference.lists?.countries.filter((country) => country.id !== "other") ?? [];

  return (
    <Card className="p-5 sm:p-7">
      <form className="flex flex-col gap-5" onSubmit={submit} noValidate>
        <div className="flex flex-wrap items-center gap-5">
          <Avatar name={form.name || brand.name} image={form.logo} shape="brand" size="lg" />
          <div className="flex min-w-0 flex-1 basis-64 flex-col gap-1.5">
            <Label htmlFor={`${id}-logo`}>{t("brandProfile.logo")}</Label>
            <input
              key={logoKey}
              id={`${id}-logo`}
              type="file"
              accept="image/png,image/jpeg"
              className="file-input h-11 w-full"
              aria-describedby={`${id}-logo-hint`}
              aria-invalid={!!logoProblem}
              disabled={upload.pending}
              onChange={(event) => void chooseLogo(event.target.files?.[0] ?? null)}
            />
            <p id={`${id}-logo-hint`} className="text-sm text-base-content/70">
              {t("brandProfile.logoHint")}
            </p>
            {logoProblem && (
              <p role="alert" className="text-sm text-error">
                {logoProblem}
              </p>
            )}
            <ErrorAlert error={upload.error} />
            {form.logo && (
              <button type="button" className="btn btn-ghost btn-sm min-h-9 self-start" onClick={() => set("logo", null)}>
                {t("brandProfile.logoRemove")}
              </button>
            )}
          </div>
        </div>

        <div className="flex flex-col gap-1.5">
          <Label htmlFor={`${id}-name`}>{t("brandProfile.name")}</Label>
          <Input
            id={`${id}-name`}
            value={form.name}
            maxLength={80}
            required
            aria-invalid={nameMissing || field === "name"}
            onChange={(event) => set("name", event.target.value)}
          />
          {(nameMissing || field === "name") && <p className="text-sm text-error">{t("brandProfile.nameRequired")}</p>}
        </div>

        <div className="grid grid-cols-[repeat(auto-fit,minmax(min(100%,200px),1fr))] gap-4">
          <div className="flex flex-col gap-1.5">
            <Label htmlFor={`${id}-industry`}>{t("brandProfile.industry")}</Label>
            <select
              id={`${id}-industry`}
              className="select h-11 w-full aria-invalid:select-error"
              value={form.industryId}
              aria-invalid={field === "industryId"}
              onChange={(event) => set("industryId", event.target.value)}
            >
              {!reference.lists && <option value={form.industryId}>{t("common.loading")}</option>}
              {reference.lists && form.industryId === "" && <option value="">{t("brandProfile.choose")}</option>}
              {reference.lists?.industries.map((item) => (
                <option key={item.id} value={item.id}>
                  {reference.label(item)}
                </option>
              ))}
            </select>
          </div>
          <div className="flex flex-col gap-1.5">
            <Label htmlFor={`${id}-country`}>{t("brandProfile.country")}</Label>
            <select
              id={`${id}-country`}
              className="select h-11 w-full aria-invalid:select-error"
              value={form.country}
              aria-invalid={field === "country"}
              onChange={(event) => set("country", event.target.value)}
            >
              {!reference.lists && <option value={form.country}>{t("common.loading")}</option>}
              {countries.map((item) => (
                <option key={item.id} value={item.id}>
                  {reference.label(item)}
                </option>
              ))}
            </select>
          </div>
          <div className="flex flex-col gap-1.5">
            <Label htmlFor={`${id}-city`}>{t("brandProfile.city")}</Label>
            <select
              id={`${id}-city`}
              className="select h-11 w-full aria-invalid:select-error"
              value={form.cityId}
              aria-invalid={field === "cityId"}
              onChange={(event) => set("cityId", event.target.value)}
            >
              {!reference.lists && <option value={form.cityId}>{t("common.loading")}</option>}
              {reference.lists && form.cityId === "" && <option value="">{t("brandProfile.choose")}</option>}
              {reference.lists?.cities.map((item) => (
                <option key={item.id} value={item.id}>
                  {reference.label(item)}
                </option>
              ))}
            </select>
          </div>
        </div>
        {listField && (
          <p role="alert" className="-mt-3 text-sm text-error">
            {t("brandProfile.chooseFromList")}
          </p>
        )}

        <div className="flex flex-col gap-1.5">
          <Label htmlFor={`${id}-website`}>{t("brandProfile.website")}</Label>
          <Input
            id={`${id}-website`}
            type="url"
            dir="ltr"
            inputMode="url"
            placeholder="https://"
            value={form.website}
            aria-invalid={field === "website"}
            aria-describedby={field === "website" ? `${id}-website-error` : undefined}
            onChange={(event) => set("website", event.target.value)}
          />
          {field === "website" && (
            <p id={`${id}-website-error`} role="alert" className="text-sm text-error">
              {t("brandProfile.websiteInvalid")}
            </p>
          )}
        </div>

        <div className="flex flex-col gap-1.5">
          <Label htmlFor={`${id}-about`}>{t("brandProfile.about")}</Label>
          <textarea
            id={`${id}-about`}
            className="textarea w-full aria-invalid:textarea-error"
            rows={5}
            value={form.description}
            aria-invalid={tooLong || field === "description"}
            aria-describedby={`${id}-about-hint`}
            onChange={(event) => set("description", event.target.value)}
          />
          <p id={`${id}-about-hint`} className="flex flex-wrap justify-between gap-x-4 text-sm text-base-content/70">
            <span>{t("brandProfile.aboutHint")}</span>
            <span className={tooLong ? "font-medium text-error" : undefined}>
              <bdi>
                {format.number(form.description.length)} / {format.number(MAX_ABOUT)}
              </bdi>
            </span>
          </p>
        </div>

        <ErrorAlert error={save.error} />
        {done && <SuccessAlert>{t("brandProfile.saved")}</SuccessAlert>}

        <div className="flex flex-wrap justify-end gap-3">
          <Button variant="ghost" onClick={cancel} disabled={save.pending}>
            {t("brandCommon.cancel")}
          </Button>
          <Button type="submit" disabled={save.pending || upload.pending || nameMissing || tooLong}>
            {save.pending && <span className="loading loading-spinner loading-sm" aria-hidden="true" />}
            {t("brandProfile.save")}
          </Button>
        </div>
      </form>
    </Card>
  );
}
