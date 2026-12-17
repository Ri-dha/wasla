"use client";

import Link from "next/link";
import { useRouter } from "next/navigation";
import { useId, useState, type FormEvent, type ReactNode } from "react";
import { PageContainer } from "@/components/layout/PageContainer";
import { PageHeader } from "@/components/layout/PageHeader";
import { ShieldIcon, WarningIcon } from "@/components/shared/icons";
import { StatusBadge } from "@/components/shared/StatusBadge";
import { Button } from "@/components/ui/button";
import { Card } from "@/components/ui/card";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { useI18n, type I18nKey } from "@/i18n/I18nProvider";
import {
  getDataSource,
  textOf,
  type Campaign,
  type CampaignInput,
  type DataError,
  type DeliverableType,
  type Platform,
} from "@/lib/data";
import { useAction, useData } from "@/lib/data/hooks";
import { routes } from "@/lib/routes";
import { NichePicker } from "./NichePicker";
import {
  amountOf,
  ConfirmDialog,
  DELIVERABLE_TYPES,
  digitsOf,
  ErrorAlert,
  groupDigits,
  LoadingBlocks,
  platformKey,
  PLATFORMS,
  SuccessAlert,
  today,
  typeKey,
  useFormat,
  useReference,
} from "./shared";

interface Draft {
  title: string;
  brief: string;
  platforms: Platform[];
  deliverableTypes: DeliverableType[];
  budgetMin: string;
  budgetMax: string;
  nicheIds: string[];
  targetCountry: string;
  followerMin: number;
  applicationDeadline: string;
  contentDueDate: string;
}

const FOLLOWER_STEPS = [0, 10_000, 50_000, 100_000];
/** The later of two `YYYY-MM-DD` days; an empty one loses. */
const laterOf = (a: string, b: string) => (a > b ? a : b);

const draftOf = (campaign: Campaign | null): Draft => ({
  title: campaign?.title ?? "",
  brief: campaign?.brief ?? "",
  platforms: campaign?.platforms ?? [],
  deliverableTypes: campaign?.deliverableTypes ?? [],
  budgetMin: campaign?.budgetMin != null ? groupDigits(String(campaign.budgetMin)) : "",
  budgetMax: campaign?.budgetMax != null ? groupDigits(String(campaign.budgetMax)) : "",
  nicheIds: campaign?.nicheIds ?? [],
  targetCountry: campaign?.targetCountry ?? "IQ",
  followerMin: campaign?.followerMin ?? 0,
  applicationDeadline: campaign?.applicationDeadline ?? "",
  contentDueDate: campaign?.contentDueDate ?? "",
});

/** What the data layer names a rejected field, as a sentence. */
const fieldMessage: Record<string, I18nKey> = {
  title: "brandEditor.errTitle",
  brief: "brandEditor.errBrief",
  platforms: "brandEditor.errPlatforms",
  deliverableTypes: "brandEditor.errTypes",
  budget: "brandEditor.errBudget",
  budgetMin: "brandEditor.errBudget",
  budgetMax: "brandEditor.errBudget",
  nicheIds: "brandEditor.errNiches",
  followerMin: "brandEditor.errFollowers",
  applicationDeadline: "brandEditor.errDeadline",
  contentDueDate: "brandEditor.errContentDue",
};

/** Create a campaign (/campaigns/new, no `campaignId`) or edit one (/campaigns/[id]/edit). */
export function CampaignEditor({ campaignId }: { campaignId?: string }) {
  const { t, locale } = useI18n();
  const ds = getDataSource();
  const { data, loading, error, reload } = useData(campaignId ? `brand:edit:${campaignId}` : null, () => ds.campaigns.get(campaignId!), [campaignId]);

  const crumbs = (last: string) => [{ label: t("pages.brandCampaigns"), href: routes.campaigns(locale) }, { label: last }];

  if (campaignId && !data) {
    return (
      <PageContainer className="max-w-[920px]">
        <PageHeader title={t("pages.campaignEdit")} breadcrumbs={crumbs(t("pages.campaignEdit"))} />
        {loading ? <LoadingBlocks rows={4} /> : <ErrorAlert error={error} onRetry={reload} />}
      </PageContainer>
    );
  }

  const campaign = data?.campaign ?? null;
  if (campaign && campaign.state !== "draft" && campaign.state !== "open") {
    return (
      <PageContainer className="max-w-[920px]">
        <PageHeader title={textOf(campaign, "title", locale)} breadcrumbs={crumbs(textOf(campaign, "title", locale))} />
        <div role="status" className="alert alert-info alert-soft">
          <span>{t("brandEditor.lockedBody")}</span>
          <Link href={routes.campaign(locale, campaign.id)} className="btn btn-outline btn-sm min-h-9">
            {t("brandEditor.backToCampaign")}
          </Link>
        </div>
      </PageContainer>
    );
  }

  return <EditorForm key={campaign?.id ?? "new"} initial={campaign} />;
}

function EditorForm({ initial }: { initial: Campaign | null }) {
  const { t, tError, locale } = useI18n();
  const format = useFormat();
  const router = useRouter();
  const ds = getDataSource();
  const reference = useReference();
  const id = useId();
  const account = useData("brand:editor-account", () => ds.session.currentUser());

  /** Set once the draft exists, so a second save updates it instead of creating another. */
  const [savedId, setSavedId] = useState<string | null>(initial?.id ?? null);
  const [draft, setDraft] = useState<Draft>(() => draftOf(initial));
  const [notice, setNotice] = useState<"draft" | "changes" | null>(null);
  const [asking, setAsking] = useState(false);
  const isOpen = initial?.state === "open";

  const set = <K extends keyof Draft>(key: K, value: Draft[K]) => {
    setNotice(null);
    setDraft((current) => ({ ...current, [key]: value }));
  };
  const toggle = <T,>(list: T[], value: T) => (list.includes(value) ? list.filter((v) => v !== value) : [...list, value]);

  const inputOf = (): CampaignInput => ({
    title: draft.title,
    // The one-line summary is rebuilt from the brief unless the brief is as it was.
    ...(initial && initial.brief === draft.brief ? { summary: initial.summary } : {}),
    brief: draft.brief,
    requirements: initial?.requirements ?? [],
    platforms: draft.platforms,
    deliverableTypes: draft.deliverableTypes,
    budgetMin: amountOf(draft.budgetMin),
    budgetMax: amountOf(draft.budgetMax),
    nicheIds: draft.nicheIds,
    targetCountry: draft.targetCountry,
    followerMin: draft.followerMin,
    applicationDeadline: draft.applicationDeadline || null,
    contentDueDate: draft.contentDueDate || null,
  });

  const persist = async (): Promise<Campaign> => {
    if (savedId) return ds.campaigns.update(savedId, inputOf());
    const created = await ds.campaigns.create(inputOf());
    setSavedId(created.id);
    // The address follows the new draft without loading the page again, so the form keeps its state.
    window.history.replaceState(null, "", routes.campaignEdit(locale, created.id));
    return created;
  };

  const save = useAction(persist);
  const publish = useAction(async () => {
    const saved = await persist();
    return ds.campaigns.publish(saved.id);
  });
  const remove = useAction(async (campaignId: string) => {
    await ds.campaigns.deleteDraft(campaignId);
    return true;
  });
  const busy = save.pending || publish.pending || remove.pending;

  const onSave = async () => {
    publish.clearError();
    setNotice(null);
    const result = await save.run();
    if (result) setNotice(isOpen ? "changes" : "draft");
  };
  const onPublish = async (event: FormEvent) => {
    event.preventDefault();
    if (isOpen) return onSave();
    save.clearError();
    setNotice(null);
    const result = await publish.run();
    if (result) router.push(routes.campaign(locale, result.id));
  };
  const onDelete = async () => {
    if (!savedId) return;
    const gone = await remove.run(savedId);
    if (gone) router.push(routes.campaigns(locale));
  };

  const failure: DataError | null = publish.error ?? save.error;
  const aboutFields = failure?.code === "validation" || failure?.code === "invalid_state";
  const badFields = aboutFields ? String(failure.details.fields ?? failure.details.field ?? "").split(",").filter(Boolean) : [];
  const bad = (...fields: string[]) => fields.some((field) => badFields.includes(field));
  const invalid = (...fields: string[]) => (bad(...fields) ? true : undefined);
  const messageOf = (field: string) => {
    if (failure?.code === "invalid_state") return t(field === "applicationDeadline" || field === "contentDueDate" ? "brandEditor.errDateLater" : "brandEditor.errLocked");
    return fieldMessage[field] ? t(fieldMessage[field]) : tError("validation");
  };
  const failureTexts = failure ? (badFields.length ? [...new Set(badFields.map(messageOf))] : [tError(failure.code)]) : [];

  const user = account.data;
  const title = initial ? (isOpen ? t("pages.campaignEdit") : t("brandEditor.titleDraft")) : t("brandEditor.titleNew");
  const followerSteps = [...new Set([...FOLLOWER_STEPS, draft.followerMin])].sort((a, b) => a - b);
  const countries = reference.lists?.countries.filter((country) => country.id !== "other") ?? [];

  return (
    <PageContainer className="max-w-[920px]">
      <PageHeader
        title={
          <span className="flex flex-wrap items-center gap-3">
            {title}
            {initial && <StatusBadge kind="campaign" state={initial.state} className="font-normal" />}
          </span>
        }
        description={isOpen ? t("brandEditor.subtitleOpen") : t("brandEditor.subtitle")}
        breadcrumbs={[{ label: t("pages.brandCampaigns"), href: routes.campaigns(locale) }, { label: title }]}
      />
      <form className="flex flex-col gap-5" onSubmit={onPublish} noValidate>
        {isOpen && (
          <div role="note" className="alert alert-info alert-soft text-sm">
            <span>{t("brandEditor.lockedNote")}</span>
          </div>
        )}
        <Section title={t("brandEditor.section1")}>
          <div className="flex flex-col gap-1.5">
            <Label htmlFor={`${id}-title`}>{t("brandEditor.campaignTitle")}</Label>
            <Input id={`${id}-title`} value={draft.title} maxLength={120} aria-invalid={invalid("title")} onChange={(event) => set("title", event.target.value)} />
          </div>
          <div className="flex flex-col gap-1.5">
            <Label htmlFor={`${id}-brief`}>{t("brandEditor.brief")}</Label>
            <textarea
              id={`${id}-brief`}
              className="textarea w-full aria-invalid:textarea-error"
              rows={6}
              value={draft.brief}
              aria-invalid={invalid("brief")}
              aria-describedby={`${id}-brief-hint`}
              onChange={(event) => set("brief", event.target.value)}
            />
            <p id={`${id}-brief-hint`} className="text-sm text-base-content/70">
              {t("brandEditor.briefHint")}
            </p>
          </div>
        </Section>

        <Section title={t("brandEditor.section2")}>
          <CheckGroup
            legend={t("brandEditor.platforms")}
            invalid={bad("platforms")}
            disabled={isOpen}
            options={PLATFORMS.map((platform) => ({ id: platform, label: t(platformKey[platform]) }))}
            value={draft.platforms}
            onToggle={(platform) => set("platforms", toggle(draft.platforms, platform))}
          />
          <CheckGroup
            legend={t("brandEditor.types")}
            invalid={bad("deliverableTypes")}
            disabled={isOpen}
            options={DELIVERABLE_TYPES.map((type) => ({ id: type, label: t(typeKey[type]) }))}
            value={draft.deliverableTypes}
            onToggle={(type) => set("deliverableTypes", toggle(draft.deliverableTypes, type))}
          />
          <div className="grid grid-cols-[repeat(auto-fit,minmax(min(100%,260px),1fr))] gap-4">
            <div className="flex flex-col gap-1.5">
              <Label htmlFor={`${id}-min`}>{t("brandEditor.budgetFrom")}</Label>
              <Input
                id={`${id}-min`}
                dir="ltr"
                inputMode="numeric"
                autoComplete="off"
                className="tabular-nums"
                value={draft.budgetMin}
                disabled={isOpen}
                aria-invalid={invalid("budget", "budgetMin")}
                aria-describedby={`${id}-budget-hint`}
                onChange={(event) => set("budgetMin", groupDigits(digitsOf(event.target.value)))}
              />
            </div>
            <div className="flex flex-col gap-1.5">
              <Label htmlFor={`${id}-max`}>{t("brandEditor.budgetTo")}</Label>
              <Input
                id={`${id}-max`}
                dir="ltr"
                inputMode="numeric"
                autoComplete="off"
                className="tabular-nums"
                value={draft.budgetMax}
                disabled={isOpen}
                aria-invalid={invalid("budget", "budgetMax")}
                aria-describedby={`${id}-budget-hint`}
                onChange={(event) => set("budgetMax", groupDigits(digitsOf(event.target.value)))}
              />
            </div>
          </div>
          <p id={`${id}-budget-hint`} className="text-sm text-base-content/70">
            {t("brandEditor.budgetHint")}
          </p>
        </Section>

        <Section title={t("brandEditor.section3")}>
          <NichePicker niches={reference.lists?.niches ?? []} value={draft.nicheIds} invalid={bad("nicheIds")} disabled={isOpen} onChange={(next) => set("nicheIds", next)} />
          <div className="grid grid-cols-[repeat(auto-fit,minmax(min(100%,260px),1fr))] gap-4">
            <div className="flex flex-col gap-1.5">
              <Label htmlFor={`${id}-country`}>{t("brandEditor.targetCountry")}</Label>
              <select id={`${id}-country`} className="select h-11 w-full" value={draft.targetCountry} disabled={isOpen} onChange={(event) => set("targetCountry", event.target.value)}>
                {!reference.lists && <option value={draft.targetCountry}>{t("common.loading")}</option>}
                {countries.map((country) => (
                  <option key={country.id} value={country.id}>
                    {reference.label(country)}
                  </option>
                ))}
              </select>
            </div>
            <div className="flex flex-col gap-1.5">
              <Label htmlFor={`${id}-followers`}>{t("brandEditor.followerMin")}</Label>
              <select
                id={`${id}-followers`}
                className="select h-11 w-full"
                value={draft.followerMin}
                disabled={isOpen}
                aria-invalid={invalid("followerMin")}
                onChange={(event) => set("followerMin", Number(event.target.value))}
              >
                {followerSteps.map((step) => (
                  <option key={step} value={step}>
                    {step === 0 ? t("brandEditor.noMinimum") : format.number(step)}
                  </option>
                ))}
              </select>
            </div>
          </div>
          <p className="text-sm text-base-content/70">{t("brandEditor.unverifiedNote")}</p>
        </Section>

        <Section title={t("brandEditor.section4")}>
          <div className="grid grid-cols-[repeat(auto-fit,minmax(min(100%,260px),1fr))] gap-4">
            <div className="flex flex-col gap-1.5">
              <Label htmlFor={`${id}-deadline`}>{t("brandEditor.deadline")}</Label>
              <Input
                id={`${id}-deadline`}
                type="date"
                min={(isOpen && initial?.applicationDeadline) || today()}
                value={draft.applicationDeadline}
                aria-invalid={invalid("applicationDeadline")}
                onChange={(event) => set("applicationDeadline", event.target.value)}
              />
            </div>
            <div className="flex flex-col gap-1.5">
              <Label htmlFor={`${id}-due`}>{t("brandEditor.contentDue")}</Label>
              <Input
                id={`${id}-due`}
                type="date"
                min={laterOf(draft.applicationDeadline || today(), (isOpen && initial?.contentDueDate) || "")}
                value={draft.contentDueDate}
                aria-invalid={invalid("contentDueDate")}
                onChange={(event) => set("contentDueDate", event.target.value)}
              />
            </div>
          </div>
        </Section>

        {failureTexts.length > 0 && (
          <div role="alert" className="alert alert-error alert-soft text-sm">
            <WarningIcon className="flex-none" />
            {failureTexts.length === 1 ? (
              <span>{failureTexts[0]}</span>
            ) : (
              <ul className="list-disc space-y-1 ps-5">
                {failureTexts.map((text) => (
                  <li key={text}>{text}</li>
                ))}
              </ul>
            )}
          </div>
        )}
        {notice && (
          <SuccessAlert>
            <span>{notice === "draft" ? t("brandEditor.draftSaved") : t("brandEditor.changesSaved")}</span>
            {notice === "changes" && savedId && (
              <Link href={routes.campaign(locale, savedId)} className="btn btn-outline btn-sm min-h-9">
                {t("brandEditor.backToCampaign")}
              </Link>
            )}
          </SuccessAlert>
        )}

        <div className="flex flex-wrap items-center justify-between gap-3">
          {isOpen && initial ? (
            <Link href={routes.campaign(locale, initial.id)} className="btn btn-ghost min-h-11">
              {t("brandEditor.backToCampaign")}
            </Link>
          ) : savedId ? (
            <Button variant="ghost" className="text-error" onClick={() => setAsking(true)} disabled={busy}>
              {t("brandEditor.deleteDraft")}
            </Button>
          ) : (
            <Link href={routes.campaigns(locale)} className="btn btn-ghost min-h-11">
              {t("brandCommon.cancel")}
            </Link>
          )}
          <div className="flex flex-wrap items-center gap-3">
            {isOpen ? (
              <Button type="submit" disabled={busy}>
                {save.pending && <span className="loading loading-spinner loading-sm" aria-hidden="true" />}
                {t("brandEditor.saveChanges")}
              </Button>
            ) : (
              <>
                <Button variant="outline" onClick={onSave} disabled={busy}>
                  {save.pending && <span className="loading loading-spinner loading-sm" aria-hidden="true" />}
                  {t("brandEditor.saveDraft")}
                </Button>
                <Button type="submit" disabled={busy}>
                  {publish.pending && <span className="loading loading-spinner loading-sm" aria-hidden="true" />}
                  {t("brandEditor.publish")}
                </Button>
              </>
            )}
          </div>
        </div>

        {!isOpen && user && (
          <div role="status" className={`alert alert-soft ${user.emailVerified && user.reviewStatus === "approved" ? "alert-info" : "alert-warning text-base-content"}`}>
            <ShieldIcon className="flex-none" />
            <span>
              {t("brandEditor.gateIntro")}{" "}
              {!user.emailVerified
                ? t("brandEditor.gateUnverified")
                : user.reviewStatus === "pending"
                  ? t("brandEditor.gatePending")
                  : user.reviewStatus === "rejected"
                    ? t("brandEditor.gateRejected")
                    : t("brandEditor.gateReady")}
            </span>
          </div>
        )}
      </form>

      <ConfirmDialog
        open={asking}
        title={t("brandEditor.deleteTitle")}
        body={t("brandEditor.deleteBody")}
        confirmLabel={t("brandEditor.deleteDraft")}
        danger
        pending={remove.pending}
        error={remove.error}
        onConfirm={onDelete}
        onClose={() => {
          setAsking(false);
          remove.clearError();
        }}
      />
    </PageContainer>
  );
}

function Section({ title, children }: { title: string; children: ReactNode }) {
  return (
    <Card className="p-5 sm:p-7">
      <section className="flex flex-col gap-4">
        <h2 className="text-xl font-semibold">{title}</h2>
        {children}
      </section>
    </Card>
  );
}

function CheckGroup<T extends string>({
  legend,
  options,
  value,
  invalid,
  disabled,
  onToggle,
}: {
  legend: string;
  options: { id: T; label: string }[];
  value: T[];
  invalid?: boolean;
  disabled?: boolean;
  onToggle: (id: T) => void;
}) {
  return (
    <fieldset className="flex flex-col gap-1" aria-invalid={invalid || undefined} disabled={disabled}>
      <legend className={`mb-1 text-sm font-medium ${invalid ? "text-error" : ""}`}>{legend}</legend>
      <div className="flex flex-wrap gap-x-5 gap-y-1">
        {options.map((option) => (
          <label key={option.id} className={`flex min-h-11 items-center gap-2 ${disabled ? "" : "cursor-pointer"}`}>
            <input type="checkbox" className="checkbox checkbox-primary" checked={value.includes(option.id)} onChange={() => onToggle(option.id)} />
            {option.label}
          </label>
        ))}
      </div>
    </fieldset>
  );
}
