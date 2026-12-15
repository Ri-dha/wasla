"use client";

import Link from "next/link";
import { useRouter, useSearchParams } from "next/navigation";
import { useId, useState, type ChangeEvent, type FormEvent } from "react";
import { Field, FormError } from "@/components/FormBits";
import { GoogleSignIn } from "@/components/GoogleSignIn";
import { ClockIcon } from "@/components/shared/icons";
import { Button } from "@/components/ui/button";
import { Card } from "@/components/ui/card";
import { Label } from "@/components/ui/label";
import { LOCALE_COOKIE, isLocale, localeNames, locales, type Locale } from "@/i18n/config";
import { useI18n, type I18nKey } from "@/i18n/I18nProvider";
import type { ApiProblem } from "@/lib/api/client";
import { useAuth } from "@/lib/auth/AuthProvider";
import { getDataSource, isDemoMode } from "@/lib/data";
import { routes } from "@/lib/routes";
import { cn } from "@/lib/utils";

type Role = "BRAND" | "CREATOR";

const DOCUMENT_ACCEPT = ".pdf,.jpg,.jpeg,.png,application/pdf,image/jpeg,image/png";
const DOCUMENT_TYPES = new Set(["application/pdf", "image/jpeg", "image/png"]);
const DOCUMENT_EXTENSIONS = /\.(pdf|jpe?g|png)$/i;
const DOCUMENT_MAX_BYTES = 10 * 1024 * 1024;

/** Why the browser refuses a chosen document, or null when it may be sent. */
function documentProblem(file: File): I18nKey | null {
  // Some systems report no MIME type; fall back to the file name.
  const typeOk = file.type ? DOCUMENT_TYPES.has(file.type) : DOCUMENT_EXTENSIONS.test(file.name);
  if (!typeOk) return "auth.documentTypeError";
  if (file.size > DOCUMENT_MAX_BYTES) return "auth.documentSizeError";
  return null;
}

export function SignupForm() {
  const { t, tError, locale } = useI18n();
  const { signup } = useAuth();
  const router = useRouter();
  const initialRole = useSearchParams().get("role") === "CREATOR" ? "CREATOR" : "BRAND";
  const [role, setRole] = useState<Role>(initialRole);
  const [language, setLanguage] = useState<Locale>(locale);
  const [reviewDocument, setReviewDocument] = useState<File | null>(null);
  const [documentError, setDocumentError] = useState<I18nKey | null>(null);
  const [problem, setProblem] = useState<ApiProblem | null>(null);
  const [pending, setPending] = useState(false);
  const documentId = useId();
  const languageId = useId();

  function chooseRole(next: Role) {
    setRole(next);
    // Each role is asked for a different document, so a file chosen for the other one is dropped.
    setReviewDocument(null);
    setDocumentError(null);
  }

  function onDocumentChange(event: ChangeEvent<HTMLInputElement>) {
    const file = event.target.files?.[0] ?? null;
    const error = file ? documentProblem(file) : null;
    if (error) event.target.value = "";
    setReviewDocument(error ? null : file);
    setDocumentError(error);
  }

  async function onSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const form = new FormData(event.currentTarget);
    setPending(true);
    setProblem(null);
    // TODO(R-05): the API does not accept the document yet. When it does, send `reviewDocument` (the
    // file held in state) with the sign-up, or upload it right after the account exists. Until
    // then the file stays in the browser and only the JSON below is sent.
    const result = await signup({
      role,
      displayName: String(form.get("displayName") ?? ""),
      email: String(form.get("email") ?? ""),
      password: String(form.get("password") ?? ""),
      locale: language,
    });
    if (!result.ok) {
      setPending(false);
      setProblem(result.problem);
      return;
    }
    if (isDemoMode && reviewDocument) {
      // Demo only: file the chosen document on the new account, so the admin reviews that very file.
      try {
        const source = getDataSource();
        const file = await source.files.upload(reviewDocument, reviewDocument.name);
        await source.profiles.submitDocument(role === "BRAND" ? "TRADE_LICENCE" : "NATIONAL_ID", file);
      } catch {
        // The account exists with the demo's sample document; the profile page can replace it.
      }
    }
    setPending(false);
    if (language !== locale) {
      document.cookie = `${LOCALE_COOKIE}=${language}; path=/; max-age=31536000; samesite=lax`;
    }
    // Straight to "check your inbox": the account cannot publish or apply until the email is verified.
    router.push(routes.verifyEmail(language));
  }

  const isBrand = role === "BRAND";
  const roles: { value: Role; label: string; hint: string }[] = [
    { value: "BRAND", label: t("auth.roleBrand"), hint: t("auth.roleBrandHint") },
    { value: "CREATOR", label: t("auth.roleCreator"), hint: t("auth.roleCreatorHint") },
  ];
  const textLink = "link link-primary";

  return (
    <>
      <Card>
        <form onSubmit={onSubmit} className="flex flex-col gap-5" noValidate>
          <fieldset>
            <legend className="mb-2 text-sm font-medium">{t("auth.role")}</legend>
            <div className="grid grid-cols-2 gap-3">
              {roles.map((r) => (
                <label
                  key={r.value}
                  className={cn(
                    "flex cursor-pointer flex-col gap-1 rounded-xl border p-4 text-start",
                    role === r.value ? "border-primary bg-primary/5 ring-1 ring-primary" : "border-base-300",
                  )}
                >
                  <span className="flex items-center justify-between gap-2">
                    <span className="font-semibold">{r.label}</span>
                    <input
                      type="radio"
                      name="role"
                      value={r.value}
                      checked={role === r.value}
                      onChange={() => chooseRole(r.value)}
                      className="radio flex-none radio-primary"
                    />
                  </span>
                  <span className="text-sm text-base-content/70">{r.hint}</span>
                </label>
              ))}
            </div>
          </fieldset>

          <Field
            name="displayName"
            label={isBrand ? t("auth.displayNameBrand") : t("auth.displayNameCreator")}
            autoComplete={isBrand ? "organization" : "name"}
            problem={problem}
            required
          />
          <Field
            name="email"
            type="email"
            label={t("auth.email")}
            placeholder="you@example.com"
            autoComplete="email"
            dir="ltr"
            problem={problem}
            required
          />
          <Field
            name="password"
            type="password"
            label={t("auth.password")}
            hint={t("auth.passwordHint")}
            autoComplete="new-password"
            minLength={8}
            dir="ltr"
            problem={problem}
            required
          />

          <fieldset className="flex min-w-0 flex-col gap-3.5 rounded-xl border border-base-300 p-4">
            <legend className="px-1.5 text-sm font-semibold">
              {isBrand ? t("auth.documentLegendBrand") : t("auth.documentLegendCreator")}
            </legend>
            <p className="text-sm text-base-content/70">{t("auth.documentIntro")}</p>
            <div className="space-y-2">
              <Label htmlFor={documentId}>
                {isBrand ? t("auth.documentLabelBrand") : t("auth.documentLabelCreator")}
              </Label>
              <input
                // A new input per role, so the browser forgets the other role's file too.
                key={role}
                id={documentId}
                type="file"
                accept={DOCUMENT_ACCEPT}
                onChange={onDocumentChange}
                aria-invalid={!!documentError}
                aria-describedby={`${documentId}-hint`}
                className={cn("file-input h-11 w-full", documentError && "file-input-error")}
              />
              {documentError && (
                <p role="alert" className="text-sm text-error">
                  {t(documentError)}
                </p>
              )}
              {reviewDocument && (
                <p className="text-sm break-all">
                  {t("auth.documentSelected")} <bdi>{reviewDocument.name}</bdi>
                </p>
              )}
            </div>
            <p id={`${documentId}-hint`} className="text-sm text-base-content/70">
              {t("auth.documentHint")}
            </p>
          </fieldset>

          <div className="space-y-2">
            <Label htmlFor={languageId}>{t("common.language")}</Label>
            <select
              id={languageId}
              name="locale"
              value={language}
              onChange={(event) => {
                if (isLocale(event.target.value)) setLanguage(event.target.value);
              }}
              className="select h-11 w-full"
            >
              {locales.map((l) => (
                <option key={l} value={l} lang={l}>
                  {localeNames[l]}
                </option>
              ))}
            </select>
          </div>

          <FormError message={problem ? tError(problem.code) : null} />
          <Button type="submit" block disabled={pending}>
            {pending ? t("common.loading") : t("auth.submitSignup")}
          </Button>
          <GoogleSignIn />
          <p className="text-center text-sm text-base-content/70">
            {t("auth.agreePrefix")}{" "}
            <Link href={routes.terms(locale)} className={textLink}>
              {t("auth.agreeTerms")}
            </Link>{" "}
            {t("auth.agreeAnd")}{" "}
            <Link href={routes.privacy(locale)} className={textLink}>
              {t("auth.agreePrivacy")}
            </Link>
            {t("auth.agreeSuffix")}
          </p>
        </form>
      </Card>

      <div role="note" className="alert alert-info alert-soft">
        <ClockIcon className="flex-none" />
        <span>{t("auth.reviewNotice")}</span>
      </div>

      <p className="text-center">
        {t("auth.haveAccount")}{" "}
        <Link href={routes.login(locale)} className="link inline-flex min-h-11 items-center font-semibold link-primary">
          {t("common.signIn")}
        </Link>
      </p>
    </>
  );
}
