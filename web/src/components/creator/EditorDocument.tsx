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
import { ErrorNotice, LoadingBlocks, Notice, useFormat } from "./common";

const ALLOWED = ["application/pdf", "image/jpeg", "image/png"];
const MAX_BYTES = 10 * 1024 * 1024;

/** The ID the creator attached at sign-up and what the admin decided; a rejected one can be replaced. */
export function EditorDocument() {
  const { t } = useI18n();
  const { reloadUser } = useAuth();
  const format = useFormat();
  const ds = getDataSource();
  const inputId = useId();
  const document = useData("my-document", () => ds.profiles.myDocument(), []);
  const [file, setFile] = useState<File | null>(null);
  const [problem, setProblem] = useState<"type" | "size" | null>(null);
  const [sent, setSent] = useState(false);

  const submit = useAction(async (chosen: File) => {
    await ds.profiles.submitDocument(chosen, chosen.name);
    await Promise.all([document.reload(), reloadUser()]);
    setFile(null);
    setSent(true);
  });

  const pick = (chosen: File | undefined) => {
    setSent(false);
    setProblem(null);
    setFile(null);
    if (!chosen) return;
    if (!ALLOWED.includes(chosen.type)) return setProblem("type");
    if (chosen.size > MAX_BYTES) return setProblem("size");
    setFile(chosen);
  };

  const doc = document.data;
  const fileUrl = useFileUrl(doc?.file).url ?? undefined;
  const canReplace = !document.loading && !document.error && (!doc || doc.decision === "rejected");

  return (
    <Card id="document" className="scroll-mt-24 gap-4 p-5 sm:p-7">
      <div>
        <h2 className="text-xl font-semibold">{t("creatorEdit.documentTitle")}</h2>
        <p className="text-sm text-base-content/70">{t("creatorEdit.documentIntro")}</p>
      </div>

      {document.loading ? (
        <LoadingBlocks rows={1} />
      ) : document.error ? (
        <ErrorNotice error={document.error} />
      ) : doc ? (
        <div className="flex flex-wrap items-center justify-between gap-3 rounded-box border border-base-300 p-4">
          <div className="flex min-w-0 items-center gap-3">
            <FileIcon className="flex-none text-base-content/70" />
            <div className="min-w-0">
              <a href={fileUrl} target="_blank" rel="noreferrer" className="link inline-flex min-h-11 items-center font-medium break-all">
                <bdi>{doc.file.name}</bdi>
              </a>
              <p className="text-sm text-base-content/70">{t("creatorEdit.documentUploaded", { date: format.longDay(doc.uploadedAt) })}</p>
            </div>
          </div>
          <StatusBadge kind="review" state={doc.decision} />
        </div>
      ) : (
        <Notice tone="warning">{t("creatorEdit.documentMissing")}</Notice>
      )}

      {doc?.decision === "pending" && <p className="text-sm text-base-content/70">{t("creatorEdit.documentPending")}</p>}
      {doc?.decision === "approved" && <p className="text-sm text-base-content/70">{t("creatorEdit.documentApproved")}</p>}
      {doc?.decision === "rejected" && (
        <Notice tone="error">
          {t("creatorEdit.documentRejected")}
          {doc.note && (
            <>
              {" "}
              {t("creatorCommon.bannerRejectedNote", { note: doc.note })}
            </>
          )}
        </Notice>
      )}

      {canReplace && (
        <div className="flex flex-col gap-2">
          <Label htmlFor={inputId}>{t("auth.documentLabelCreator")}</Label>
          <input
            id={inputId}
            type="file"
            accept=".pdf,.jpg,.jpeg,.png,application/pdf,image/jpeg,image/png"
            className="file-input h-11 w-full"
            aria-describedby={`${inputId}-hint`}
            disabled={submit.pending}
            onChange={(event) => pick(event.target.files?.[0])}
          />
          <p id={`${inputId}-hint`} className="text-sm text-base-content/70">
            {t("auth.documentHint")}
          </p>
          {problem && <p className="text-sm text-error">{problem === "type" ? t("auth.documentTypeError") : t("auth.documentSizeError")}</p>}
          <ErrorNotice error={submit.error} />
          <Button className="self-start" disabled={!file || submit.pending} onClick={() => file && void submit.run(file)}>
            {submit.pending && <span className="loading loading-spinner loading-xs" />}
            {t("creatorEdit.documentSubmit")}
          </Button>
        </div>
      )}
      {sent && <Notice>{t("creatorEdit.documentSent")}</Notice>}
    </Card>
  );
}
