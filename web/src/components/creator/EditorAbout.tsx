"use client";

import { useId, useState, type FormEvent } from "react";
import { Button } from "@/components/ui/button";
import { Card } from "@/components/ui/card";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { useI18n } from "@/i18n/I18nProvider";
import { useAuth } from "@/lib/auth/AuthProvider";
import { getDataSource, type CreatorProfileView, type FileRef } from "@/lib/data";
import { useAction } from "@/lib/data/hooks";
import { Avatar, ErrorNotice, Notice, useFormat, useReference } from "./common";

const BIO_MAX = 600;
const MAX_NICHES = 3;
const PHOTO_MAX_BYTES = 10 * 1024 * 1024;
const PHOTO_TYPES = ["image/jpeg", "image/png"];

/** "About you": photo, name, bio, niches, where the creator is and the languages they create in. */
export function EditorAbout({ view, onSaved, onCancel }: { view: CreatorProfileView; onSaved: () => Promise<void>; onCancel: () => void }) {
  const { t } = useI18n();
  const { reloadUser } = useAuth();
  const format = useFormat();
  const reference = useReference();
  const ds = getDataSource();
  const id = useId();
  const { profile } = view;

  const [displayName, setDisplayName] = useState(profile.displayName);
  const [bio, setBio] = useState(profile.bio);
  const [nicheIds, setNicheIds] = useState(profile.nicheIds);
  const [country, setCountry] = useState(profile.country);
  const [cityId, setCityId] = useState(profile.cityId);
  const [languageIds, setLanguageIds] = useState(profile.languageIds);
  const [photo, setPhoto] = useState<FileRef | null>(profile.photo);
  const [photoProblem, setPhotoProblem] = useState<"type" | "size" | null>(null);
  const [saved, setSaved] = useState(false);

  const upload = useAction((file: File) => ds.files.upload(file, file.name, "AVATAR"));
  const save = useAction(() => ds.profiles.updateCreator({ displayName, photo, bio, nicheIds, country, cityId, languageIds }));

  const nameMissing = !displayName.trim();
  const nichesWrong = nicheIds.length < 1 || nicheIds.length > MAX_NICHES;
  const [showProblems, setShowProblems] = useState(false);
  const field = save.error?.code === "validation" ? save.error.details.field : undefined;

  const pickPhoto = async (file: File | undefined) => {
    setPhotoProblem(null);
    if (!file) return;
    if (!PHOTO_TYPES.includes(file.type)) return setPhotoProblem("type");
    if (file.size > PHOTO_MAX_BYTES) return setPhotoProblem("size");
    const ref = await upload.run(file);
    if (ref) setPhoto(ref);
  };

  const submit = async (event: FormEvent) => {
    event.preventDefault();
    setSaved(false);
    if (nameMissing || nichesWrong) return setShowProblems(true);
    setShowProblems(false);
    const result = await save.run();
    if (!result) return;
    setSaved(true);
    await Promise.all([onSaved(), reloadUser()]);
  };

  const niches = reference.lists?.niches ?? [];
  const countries = (reference.lists?.countries ?? []).filter((c) => c.id !== "other");

  return (
    <Card className="p-5 sm:p-7">
      <form onSubmit={submit} noValidate className="flex flex-col gap-5">
        <h2 className="text-xl font-semibold">{t("creatorEdit.aboutTitle")}</h2>

        <div className="flex flex-wrap items-center gap-5">
          <Avatar name={displayName || profile.displayName} image={photo} size="lg" />
          <div className="flex min-w-0 flex-[1_1_260px] flex-col gap-2">
            <Label htmlFor={`${id}-photo`}>{t("creatorEdit.photo")}</Label>
            <input
              id={`${id}-photo`}
              type="file"
              accept="image/png,image/jpeg"
              className="file-input h-11 w-full"
              aria-describedby={`${id}-photo-hint`}
              disabled={upload.pending}
              onChange={(event) => {
                void pickPhoto(event.target.files?.[0]);
                event.target.value = "";
              }}
            />
            <p id={`${id}-photo-hint`} className="text-sm text-base-content/70">
              {upload.pending ? t("creatorEdit.photoUploading") : t("creatorEdit.photoHint")}
            </p>
            {photoProblem && <p className="text-sm text-error">{photoProblem === "type" ? t("creatorEdit.photoTypeError") : t("auth.documentSizeError")}</p>}
            <ErrorNotice error={upload.error} />
            {photo && (
              <Button variant="ghost" size="sm" className="self-start" onClick={() => setPhoto(null)}>
                {t("creatorEdit.photoRemove")}
              </Button>
            )}
          </div>
        </div>

        <div className="space-y-2">
          <Label htmlFor={`${id}-name`}>{t("creatorEdit.displayName")}</Label>
          <Input
            id={`${id}-name`}
            value={displayName}
            maxLength={80}
            aria-invalid={(showProblems && nameMissing) || field === "displayName"}
            onChange={(event) => setDisplayName(event.target.value)}
          />
          {((showProblems && nameMissing) || field === "displayName") && <p className="text-sm text-error">{t("creatorEdit.displayNameRequired")}</p>}
        </div>

        <div className="space-y-2">
          <Label htmlFor={`${id}-bio`}>{t("creatorEdit.bio")}</Label>
          <textarea
            id={`${id}-bio`}
            className="textarea w-full"
            rows={4}
            dir="auto"
            maxLength={BIO_MAX}
            value={bio}
            aria-describedby={`${id}-bio-count`}
            onChange={(event) => setBio(event.target.value)}
          />
          <p id={`${id}-bio-count`} className="text-sm text-base-content/70 tabular-nums">
            {t("creatorCommon.charCount", { count: format.number(bio.length), max: format.number(BIO_MAX) })}
          </p>
        </div>

        <div className="space-y-2">
          <Label htmlFor={`${id}-niche`}>{t("creatorEdit.niches")}</Label>
          {nicheIds.length > 0 && (
            <ul className="flex flex-wrap gap-1.5">
              {nicheIds.map((nicheId) => (
                <li key={nicheId} className="badge h-auto gap-1 py-0 pe-0 badge-neutral">
                  {reference.label("niches", nicheId)}
                  <button
                    type="button"
                    className="btn btn-circle size-9 min-h-9 text-neutral-content btn-ghost btn-sm"
                    aria-label={t("creatorEdit.nicheRemove", { niche: reference.label("niches", nicheId) })}
                    onClick={() => setNicheIds(nicheIds.filter((n) => n !== nicheId))}
                  >
                    <span aria-hidden="true">×</span>
                  </button>
                </li>
              ))}
            </ul>
          )}
          <select
            id={`${id}-niche`}
            className="select h-11 w-full"
            value=""
            disabled={nicheIds.length >= MAX_NICHES}
            aria-invalid={(showProblems && nichesWrong) || field === "nicheIds"}
            onChange={(event) => event.target.value && setNicheIds([...nicheIds, event.target.value])}
          >
            <option value="">{nicheIds.length >= MAX_NICHES ? t("creatorEdit.nichesFull") : t("creatorEdit.nicheAdd")}</option>
            {niches
              .filter((niche) => !nicheIds.includes(niche.id))
              .map((niche) => (
                <option key={niche.id} value={niche.id}>
                  {reference.label("niches", niche.id)}
                </option>
              ))}
          </select>
          {((showProblems && nichesWrong) || field === "nicheIds") && <p className="text-sm text-error">{t("creatorEdit.nichesRequired")}</p>}
        </div>

        <div className="grid gap-4 sm:grid-cols-2">
          <div className="space-y-2">
            <Label htmlFor={`${id}-country`}>{t("creatorEdit.country")}</Label>
            <select id={`${id}-country`} className="select h-11 w-full" value={country} onChange={(event) => setCountry(event.target.value)}>
              {countries.map((item) => (
                <option key={item.id} value={item.id}>
                  {reference.label("countries", item.id)}
                </option>
              ))}
            </select>
          </div>
          <div className="space-y-2">
            <Label htmlFor={`${id}-city`}>{t("creatorEdit.city")}</Label>
            <select
              id={`${id}-city`}
              className="select h-11 w-full"
              value={cityId}
              aria-invalid={field === "cityId"}
              onChange={(event) => setCityId(event.target.value)}
            >
              {!cityId && <option value="">{t("creatorEdit.cityChoose")}</option>}
              {(reference.lists?.cities ?? []).map((item) => (
                <option key={item.id} value={item.id}>
                  {reference.label("cities", item.id)}
                </option>
              ))}
            </select>
          </div>
        </div>

        <fieldset className="flex flex-col gap-1">
          <legend className="mb-2 text-sm font-medium">{t("creatorEdit.languages")}</legend>
          <div className="flex flex-wrap gap-x-6 gap-y-1">
            {(reference.lists?.languages ?? []).map((item) => (
              <label key={item.id} className="flex min-h-11 cursor-pointer items-center gap-2">
                <input
                  type="checkbox"
                  className="checkbox checkbox-primary"
                  checked={languageIds.includes(item.id)}
                  onChange={(event) => setLanguageIds(event.target.checked ? [...languageIds, item.id] : languageIds.filter((l) => l !== item.id))}
                />
                {reference.label("languages", item.id)}
              </label>
            ))}
          </div>
          {field === "languageIds" && <p className="text-sm text-error">{t("creatorDashboard.missing_languages")}</p>}
        </fieldset>

        {saved && <Notice>{t("creatorEdit.saved")}</Notice>}
        {save.error && field !== "displayName" && field !== "nicheIds" && field !== "languageIds" && <ErrorNotice error={save.error} />}

        <div className="flex flex-wrap justify-end gap-3">
          <Button variant="ghost" onClick={onCancel} disabled={save.pending}>
            {t("creatorCommon.cancel")}
          </Button>
          <Button type="submit" disabled={save.pending || upload.pending}>
            {save.pending && <span className="loading loading-spinner loading-xs" />}
            {t("creatorEdit.save")}
          </Button>
        </div>
      </form>
    </Card>
  );
}
