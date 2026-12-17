"use client";

import { useId, useState } from "react";
import { FileIcon } from "@/components/shared/icons";
import { StatusBadge } from "@/components/shared/StatusBadge";
import { Button } from "@/components/ui/button";
import { Card } from "@/components/ui/card";
import { Label } from "@/components/ui/label";
import { useI18n } from "@/i18n/I18nProvider";
import { useAuth } from "@/lib/auth/AuthProvider";
import { getDataSource } from "@/lib/data";
import { useAction, useData } from "@/lib/data/hooks";
import { useFileUrl } from "@/lib/data/useFileUrl";
import { ErrorAlert, SuccessAlert, useFormat } from "./shared";

const DOCUMENT_TYPES = ["application/pdf", "image/jpeg", "image/png"];
const MAX_DOCUMENT_BYTES = 10 * 1024 * 1024;

/** The brand's sign-up document and what the admin decided; a rejected one can be replaced. */
export function DocumentStatusCard() {
  const { t } = useI18n();
  const format = useFormat();
  const ds = getDataSource();
  const { reloadUser } = useAuth();
  const inputId = useId();
  const { data: document, loading, error, reload } = useData("brand:document", () => ds.profiles.myDocument());
  const fileUrl = useFileUrl(document?.file).url ?? undefined;
  const [file, setFile] = useState<File | null>(null);
  const [fileProblem, setFileProblem] = useState<string | null>(null);
  const [sent, setSent] = useState(false);
  const submit = useAction(async (chosen: File) => {
    const document = await ds.profiles.submitDocument(chosen, chosen.name);
    // The account is in review again: the banners read that from the signed-in user.
    await reloadUser();
    return document;
  });

  const choose = (chosen: File | null) => {
    setSent(false);
    setFileProblem(null);
    setFile(null);
    if (!chosen) return;
    if (!DOCUMENT_TYPES.includes(chosen.type)) return setFileProblem(t("auth.documentTypeError"));
    if (chosen.size > MAX_DOCUMENT_BYTES) return setFileProblem(t("auth.documentSizeError"));
    setFile(chosen);
  };

  const send = async () => {
    if (!file) return;
    const result = await submit.run(file);
    if (!result) return;
    setFile(null);
    setSent(true);
    await reload();
  };

  const canReplace = !loading && (!document || document.decision === "rejected");

  return (
    <Card className="gap-4 p-5 sm:p-7">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <h2 className="text-xl font-semibold">{t("brandProfile.documentTitle")}</h2>
        {document && <StatusBadge kind="review" state={document.decision} />}
      </div>
      <p className="text-sm text-base-content/70">{t("brandProfile.documentIntro")}</p>
      {loading && <div className="skeleton h-12 w-full" role="status" aria-label={t("common.loading")} />}
      <ErrorAlert error={error} onRetry={reload} />
      {document && (
        <>
          <div className="flex flex-wrap items-center gap-3">
            <span aria-hidden="true" className="flex size-11 flex-none items-center justify-center rounded-box bg-base-200 text-base-content/70">
              <FileIcon />
            </span>
            <div className="min-w-0">
              <a href={fileUrl} target="_blank" rel="noreferrer" className="link font-medium break-all link-primary" dir="ltr">
                {document.file.name}
              </a>
              <p className="text-sm text-base-content/70">
                {t("brandProfile.documentKind")} · {t("brandProfile.documentUploaded", { date: format.fullDay(document.uploadedAt) })}
              </p>
            </div>
          </div>
          {document.decision === "pending" && <p className="text-sm">{t("brandProfile.documentPending")}</p>}
          {document.decision === "approved" && <p className="text-sm">{t("brandProfile.documentApproved")}</p>}
          {document.decision === "rejected" && (
            <div role="alert" className="alert alert-error alert-soft text-sm">
              <div>
                <p className="font-medium">{t("brandProfile.documentRejected")}</p>
                {document.note && <p>{t("brandProfile.documentNote", { note: document.note })}</p>}
              </div>
            </div>
          )}
        </>
      )}
      {!loading && !document && !error && <p className="text-sm">{t("brandProfile.documentMissing")}</p>}
      {sent && <SuccessAlert>{t("brandProfile.documentSent")}</SuccessAlert>}
      {canReplace && (
        <div className="flex flex-col gap-2">
          <Label htmlFor={inputId}>{document ? t("brandProfile.documentReplace") : t("brandProfile.documentAttach")}</Label>
          <div className="flex flex-wrap items-center gap-3">
            <input
              key={sent ? "sent" : "pick"}
              id={inputId}
              type="file"
              accept=".pdf,.jpg,.jpeg,.png,application/pdf,image/jpeg,image/png"
              className="file-input h-11 w-full max-w-md"
              aria-invalid={!!fileProblem}
              aria-describedby={`${inputId}-hint`}
              onChange={(event) => choose(event.target.files?.[0] ?? null)}
            />
            <Button variant="outline" onClick={send} disabled={!file || submit.pending}>
              {submit.pending && <span className="loading loading-spinner loading-sm" aria-hidden="true" />}
              {t("brandProfile.documentSubmit")}
            </Button>
          </div>
          <p id={`${inputId}-hint`} className="text-sm text-base-content/70">
            {t("auth.documentHint")}
          </p>
          {fileProblem && (
            <p role="alert" className="text-sm text-error">
              {fileProblem}
            </p>
          )}
          <ErrorAlert error={submit.error} />
        </div>
      )}
    </Card>
  );
}
