"use client";

import Link from "next/link";
import { useRouter, useSearchParams } from "next/navigation";
import { useId, useRef, useState, type FormEvent } from "react";
import { FormError } from "@/components/FormBits";
import { PageContainer } from "@/components/layout/PageContainer";
import { PageHeader } from "@/components/layout/PageHeader";
import { Button, buttonVariants } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { LOCALE_COOKIE, localeNames, locales, type Locale } from "@/i18n/config";
import { useI18n, type I18nKey } from "@/i18n/I18nProvider";
import { useAuth } from "@/lib/auth/AuthProvider";
import { getDataSource, isDataError, isDemoMode, type DeletePreview, type FileRef, type NotificationPrefs, type NotificationTopic, type User } from "@/lib/data";
import { useAction, useData } from "@/lib/data/hooks";
import { routes } from "@/lib/routes";
import { cn } from "@/lib/utils";
import { PageLoading } from "./PageLoading";
import { DeleteAccountDialog } from "./settings/DeleteAccountDialog";
import { PasswordDialog } from "./settings/PasswordDialog";
import { SavedNote, SettingRow, SettingsSection } from "./settings/SettingsBits";
import { DownloadIcon } from "./shellIcons";
import { timeAgo } from "./time";

const topics: { topic: NotificationTopic; label: I18nKey }[] = [
  { topic: "applications", label: "shellSettings.noticeApplications" },
  { topic: "terms", label: "shellSettings.noticeTerms" },
  { topic: "deliverables", label: "shellSettings.noticeDeliverables" },
  { topic: "payments", label: "shellSettings.noticePayments" },
  { topic: "messages", label: "shellSettings.noticeMessages" },
];

const roleNames: Record<User["role"], I18nKey> = {
  BRAND: "shellCommon.roleBrand",
  CREATOR: "shellCommon.roleCreator",
  ADMIN: "shellCommon.roleAdmin",
};

/** Account settings (/settings): account, language, email notices, delete account, log out. */
export function SettingsPage() {
  const { t, tError } = useI18n();
  const { user } = useAuth();
  const ds = getDataSource();
  // The full account (password date, Google link); `useAuth().user` only carries the basics.
  const me = useData(`settings-me:${user?.id}`, () => ds.session.currentUser());
  const prefs = useData(`settings-prefs:${user?.id}`, () => ds.settings.getNotificationPrefs());

  if (me.loading || prefs.loading) return <PageLoading />;
  const error = me.error ?? prefs.error;
  if (error || !me.data || !prefs.data) {
    return (
      <PageContainer narrow>
        <PageHeader title={t("pages.settings")} />
        <FormError message={tError(error?.code ?? "not_signed_in")} />
        <Button variant="outline" className="self-start" onClick={() => void Promise.all([me.reload(), prefs.reload()])}>
          {t("shellCommon.retry")}
        </Button>
      </PageContainer>
    );
  }
  return <SettingsForm me={me.data} prefs={prefs.data} reload={() => Promise.all([me.reload(), prefs.reload()]).then(() => undefined)} />;
}

function SettingsForm({ me, prefs, reload }: { me: User; prefs: NotificationPrefs; reload: () => Promise<void> }) {
  const { t, tError, locale } = useI18n();
  const { logout, reloadUser } = useAuth();
  const router = useRouter();
  const searchParams = useSearchParams();
  const ds = getDataSource();
  const emailId = useId();
  const emailPasswordId = useId();
  const passwordDialog = useRef<HTMLDialogElement>(null);
  const deleteDialog = useRef<HTMLDialogElement>(null);

  // Drafts: null means "as saved".
  const [emailDraft, setEmailDraft] = useState<string | null>(null);
  const [emailPassword, setEmailPassword] = useState("");
  const [languageDraft, setLanguageDraft] = useState<Locale | null>(null);
  const [prefsDraft, setPrefsDraft] = useState<NotificationPrefs | null>(null);
  const [saving, setSaving] = useState(false);
  const [saveError, setSaveError] = useState<{ code: string; where: "email" | "other" } | null>(null);
  const [note, setNote] = useState<"saved" | "savedEmail" | "password" | null>(searchParams.get("saved") ? "saved" : null);
  const [exported, setExported] = useState<FileRef | null>(null);
  const exportData = useAction(() => ds.settings.exportMyData());
  const [deletePreview, setDeletePreview] = useState<DeletePreview | null>(null);
  const loadDeletePreview = useAction(() => ds.settings.deletePreview());

  const email = emailDraft ?? me.email;
  const language = languageDraft ?? locale;
  const notices = prefsDraft ?? prefs;
  const emailChanged = email.trim().toLowerCase() !== me.email.toLowerCase();
  const languageChanged = language !== locale;
  const prefsChanged = topics.some(({ topic }) => notices[topic] !== prefs[topic]);
  const dirty = emailChanged || languageChanged || prefsChanged;

  async function onSave(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (!dirty || saving) return;
    setSaving(true);
    setSaveError(null);
    setNote(null);
    let where: "email" | "other" = "email";
    try {
      if (emailChanged) await ds.settings.changeEmail({ email, password: emailPassword });
      where = "other";
      if (prefsChanged) await ds.settings.setNotificationPrefs(notices);
      if (languageChanged) await ds.settings.setLanguage(language);
      // Keeping the saved language in step with the page's is a courtesy: it must not fail a save of something else.
      else if (language !== me.locale) await ds.settings.setLanguage(language).catch(() => undefined);
    } catch (reason) {
      setSaveError({ code: isDataError(reason) ? reason.code : "generic", where });
      setSaving(false);
      return;
    }
    await reloadUser();
    if (languageChanged) {
      // Same as the language switcher in the nav: remember the choice, then open this page in it.
      document.cookie = `${LOCALE_COOKIE}=${language}; path=/; max-age=31536000; samesite=lax`;
      // This page's state is kept for the way back, so leave it clean before going.
      setEmailDraft(null);
      setEmailPassword("");
      setPrefsDraft(null);
      setLanguageDraft(null);
      setSaving(false);
      router.push(`${routes.settings(language)}?saved=1`);
      return;
    }
    await reload();
    setEmailDraft(null);
    setEmailPassword("");
    setPrefsDraft(null);
    setSaving(false);
    setNote(emailChanged ? "savedEmail" : "saved");
  }

  function openDeleteDialog() {
    setDeletePreview(null);
    deleteDialog.current?.showModal();
    void loadDeletePreview.run().then((found) => found && setDeletePreview(found));
  }

  async function onExport() {
    const file = await exportData.run();
    if (!file) return;
    setExported(file);
    const link = document.createElement("a");
    link.href = file.url;
    link.download = file.name;
    document.body.append(link);
    link.click();
    link.remove();
  }

  const emailError = saveError?.where === "email" ? saveError.code : null;
  const profileLabel: I18nKey | null =
    me.role === "BRAND" ? "shellSettings.editBrandProfile" : me.role === "CREATOR" ? "shellSettings.editCreatorProfile" : null;
  const smallOutline = buttonVariants({ variant: "outline", size: "sm", className: "min-h-11" });

  return (
    <PageContainer narrow>
      <PageHeader title={t("pages.settings")} description={t("shellSettings.intro")} />

      <form onSubmit={onSave} className="flex flex-col gap-6" noValidate>
        <SettingsSection id="account" title={t("shellSettings.accountTitle")}>
          <div className="space-y-2">
            <Label htmlFor={emailId}>{t("auth.email")}</Label>
            <div className="flex flex-wrap items-center gap-x-3 gap-y-2">
              <Input
                id={emailId}
                type="email"
                dir="ltr"
                autoComplete="email"
                value={email}
                onChange={(event) => setEmailDraft(event.target.value)}
                aria-invalid={!!emailError}
                aria-describedby={`${emailId}-hint`}
                className="min-w-0 flex-1 basis-56"
              />
              {me.emailVerified ? (
                <span className="badge badge-success badge-soft flex-none">{t("status.verification_verified")}</span>
              ) : (
                <>
                  <span className="badge badge-warning badge-soft flex-none">{t("status.verification_unverified")}</span>
                  <Link href={routes.verifyEmail(locale)} className="link inline-flex min-h-11 flex-none items-center text-sm font-semibold link-primary">
                    {t("shellSettings.verifyNow")}
                  </Link>
                </>
              )}
            </div>
            <p id={`${emailId}-hint`} className="text-sm text-base-content/70">
              {emailChanged ? t("shellSettings.emailChangeHint") : t("shellSettings.emailHint")}
            </p>
            {emailChanged && (
              <div className="space-y-2">
                <Label htmlFor={emailPasswordId}>{t("shellSettings.emailPassword")}</Label>
                <Input
                  id={emailPasswordId}
                  type="password"
                  dir="ltr"
                  autoComplete="current-password"
                  value={emailPassword}
                  onChange={(event) => setEmailPassword(event.target.value)}
                  aria-invalid={emailError === "wrong_credentials"}
                  className="max-w-sm"
                />
              </div>
            )}
            {emailError && (
              <FormError
                message={
                  emailError === "validation"
                    ? t("shellSettings.emailInvalid")
                    : emailError === "wrong_credentials"
                      ? t("shellSettings.passwordCurrentWrong")
                      : tError(emailError)
                }
              />
            )}
            {me.pendingEmail && !emailChanged && <PendingEmail email={me.pendingEmail} />}
          </div>

          <SettingRow
            label={t("auth.password")}
            value={t("shellSettings.passwordChanged", { when: timeAgo(me.passwordChangedAt, locale) })}
            action={
              <button type="button" className={smallOutline} onClick={() => passwordDialog.current?.showModal()}>
                {t("shellSettings.passwordChange")}
              </button>
            }
          />
          {note === "password" && <SavedNote>{t("shellSettings.passwordSaved")}</SavedNote>}

          <SettingRow
            label={t("shellSettings.googleTitle")}
            value={me.googleLinked ? t("shellSettings.googleLinked") : t("shellSettings.googleNotLinked")}
            action={
              <>
                <span className="badge badge-ghost">{t("shellSettings.comingSoon")}</span>
                {!me.googleLinked && (
                  <button type="button" className={smallOutline} disabled>
                    {t("shellSettings.googleLink")}
                  </button>
                )}
              </>
            }
          />

          <SettingRow
            label={t("dashboard.accountType")}
            value={t("shellSettings.accountTypeValue", { role: t(roleNames[me.role]) })}
            action={
              profileLabel && (
                <Link href={routes.profile(locale)} className={buttonVariants({ variant: "ghost", size: "sm", className: "min-h-11" })}>
                  {t(profileLabel)}
                </Link>
              )
            }
          />

          <SettingRow
            label={t("shellSettings.exportTitle")}
            value={t("shellSettings.exportBody")}
            action={
              <button type="button" className={smallOutline} disabled={exportData.pending} onClick={() => void onExport()}>
                <DownloadIcon width={16} height={16} />
                {exportData.pending ? t("common.loading") : t("shellSettings.exportButton")}
              </button>
            }
          />
          {exportData.error && <FormError message={tError(exportData.error.code)} />}
          {exported && !exportData.error && (
            <SavedNote>
              {t("shellSettings.exportReady")}{" "}
              <a href={exported.url} download={exported.name} className="link font-semibold" dir="ltr">
                {exported.name}
              </a>
            </SavedNote>
          )}
        </SettingsSection>

        <SettingsSection id="language" title={t("common.language")}>
          <fieldset className="grid grid-cols-1 gap-3 sm:grid-cols-3">
            <legend className="sr-only">{t("common.language")}</legend>
            {locales.map((l) => (
              <label
                key={l}
                className={cn(
                  "flex min-h-14 cursor-pointer items-center justify-between gap-3 rounded-box border p-3.5 font-medium",
                  language === l ? "border-primary outline outline-1 outline-primary" : "border-base-300",
                )}
              >
                <span lang={l}>{localeNames[l]}</span>
                <input type="radio" name="language" value={l} checked={language === l} onChange={() => setLanguageDraft(l)} className="radio radio-primary" />
              </label>
            ))}
          </fieldset>
          <p className="text-sm text-base-content/70">{t("shellSettings.languageHint")}</p>
        </SettingsSection>

        <SettingsSection id="email-notices" title={t("shellSettings.noticesTitle")} intro={t("shellSettings.noticesIntro")}>
          <div className="flex flex-col">
            {topics.map(({ topic, label }) => (
              <label key={topic} className="flex min-h-11 cursor-pointer items-center justify-between gap-4 py-1.5">
                <span>{t(label)}</span>
                <input
                  type="checkbox"
                  className="toggle flex-none toggle-primary"
                  checked={notices[topic]}
                  onChange={(event) => setPrefsDraft({ ...notices, [topic]: event.target.checked })}
                />
              </label>
            ))}
          </div>
        </SettingsSection>

        <div aria-live="polite" className="flex flex-col gap-3">
          {saveError?.where === "other" && <FormError message={tError(saveError.code)} />}
          {saveError?.where === "email" && <FormError message={t("shellSettings.saveFailedEmail")} />}
          {note === "saved" && <SavedNote>{t("shellSettings.saved")}</SavedNote>}
          {note === "savedEmail" && <SavedNote>{t("shellSettings.savedEmail")}</SavedNote>}
          <div className="flex flex-wrap items-center justify-end gap-3">
            {dirty && !saving && <span className="text-sm text-base-content/70">{t("shellSettings.unsaved")}</span>}
            <Button type="submit" disabled={!dirty || saving || (emailChanged && !emailPassword)}>
              {saving ? t("common.loading") : t("shellSettings.save")}
            </Button>
          </div>
        </div>
      </form>

      <SettingsSection id="delete-account" title={t("shellSettings.deleteTitle")} danger>
        <p className="text-base-content/70">{t("shellSettings.deleteBody")}</p>
        {me.role === "ADMIN" ? (
          <p className="text-sm text-base-content/70">{t("shellSettings.deleteAdmin")}</p>
        ) : (
          <button type="button" className="btn min-h-11 self-start btn-outline btn-error" onClick={openDeleteDialog}>
            {t("shellSettings.deleteButton")}
          </button>
        )}
      </SettingsSection>

      <div className="flex justify-center">
        <Button variant="ghost" onClick={() => void logout(routes.login(locale))}>
          {t("shellSettings.logOut")}
        </Button>
      </div>

      <PasswordDialog
        dialogRef={passwordDialog}
        onChanged={() => {
          setNote("password");
          void reload();
        }}
      />
      <DeleteAccountDialog
        dialogRef={deleteDialog}
        email={me.email}
        preview={deletePreview}
        previewLoading={loadDeletePreview.pending}
        previewError={loadDeletePreview.error}
      />
    </PageContainer>
  );
}

/** The new address waits for its link; the current one works until then. */
function PendingEmail({ email }: { email: string }) {
  const { t, locale } = useI18n();
  const [before, after] = t("shellSettings.emailPending").split("{email}");
  return (
    <div role="status" className="alert alert-info alert-soft flex-col items-start gap-1 text-sm">
      <span>
        {before}
        <bdi dir="ltr" className="font-semibold">
          {email}
        </bdi>
        {after}
      </span>
      {isDemoMode && (
        <Link href={`${routes.confirmEmail(locale)}?token=demo`} className="link inline-flex min-h-11 items-center font-semibold">
          {t("shellSettings.emailPendingDemo")}
        </Link>
      )}
    </div>
  );
}
