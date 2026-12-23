"use client";

import { useEffect, useId, useRef, useState, type ReactNode } from "react";
import { CheckIcon, FileIcon, WarningIcon } from "@/components/shared/icons";
import { Label } from "@/components/ui/label";
import { useI18n } from "@/i18n/I18nProvider";
import { getDataSource, type DataError, type FilePurpose, type FileRef } from "@/lib/data";
import { useAction } from "@/lib/data/hooks";
import { useFileUrl } from "@/lib/data/useFileUrl";
import { cn } from "@/lib/utils";
import { MAX_FILE_BYTES, useDealFormat } from "./format";

/** A translated data-layer error next to the control that caused it. */
export function ErrorNote({ error, className }: { error: DataError | null | undefined; className?: string }) {
  const { tError } = useI18n();
  if (!error) return null;
  return (
    <div role="alert" className={cn("alert alert-error alert-soft text-sm", className)}>
      <WarningIcon className="flex-none" />
      <span>{tError(error.code)}</span>
    </div>
  );
}

/** daisyUI `modal` on a native dialog: Escape and the backdrop close it. */
export function Dialog({
  open,
  onClose,
  title,
  children,
}: {
  open: boolean;
  onClose: () => void;
  title: string;
  children: ReactNode;
}) {
  const { t } = useI18n();
  const ref = useRef<HTMLDialogElement>(null);
  const titleId = useId();
  useEffect(() => {
    const dialog = ref.current;
    if (!dialog) return;
    if (open && !dialog.open) dialog.showModal();
    if (!open && dialog.open) dialog.close();
  }, [open]);
  return (
    <dialog ref={ref} className="modal" aria-labelledby={titleId} onClose={onClose}>
      <div className="modal-box flex flex-col gap-4">
        <h2 id={titleId} className="text-lg font-semibold">
          {title}
        </h2>
        {open && children}
      </div>
      <form method="dialog" className="modal-backdrop">
        <button type="submit">{t("dealsCommon.close")}</button>
      </form>
    </dialog>
  );
}

/** A short "done" message in the corner that goes away by itself. */
export function useToast() {
  const [message, setMessage] = useState<{ text: string; id: number } | null>(null);
  const counter = useRef(0);
  useEffect(() => {
    if (!message) return;
    const timer = setTimeout(() => setMessage(null), 6000);
    return () => clearTimeout(timer);
  }, [message]);
  const toast = (
    <div className="toast toast-end toast-bottom z-50" aria-live="polite">
      {message && (
        <div role="status" className="alert alert-success max-w-[min(90vw,28rem)] whitespace-normal">
          <CheckIcon className="flex-none" />
          <span>{message.text}</span>
        </div>
      )}
    </div>
  );
  const show = (text: string) => setMessage({ text, id: ++counter.current });
  return { toast, show };
}

/** A stored file as a link: icon, name, size. */
export function FileChip({ file, className }: { file: FileRef; className?: string }) {
  const { fileSize } = useDealFormat();
  const { url } = useFileUrl(file);
  return (
    <a
      href={url ?? undefined}
      target="_blank"
      rel="noreferrer"
      className={cn(
        "inline-flex min-h-9 max-w-full items-center gap-2 rounded-lg bg-base-200 px-3 py-1.5 text-sm text-base-content hover:underline",
        className,
      )}
    >
      <FileIcon width={16} height={16} className="flex-none" />
      <bdi className="truncate">{file.name}</bdi>
      <span className="flex-none whitespace-nowrap text-base-content/70">{fileSize(file.size)}</span>
    </a>
  );
}

/** Picks one file, stores it through the data layer and hands back its reference. */
export function FileUpload({
  label,
  value,
  onChange,
  accept,
  purpose,
}: {
  label: string;
  value: FileRef | null;
  onChange: (file: FileRef | null) => void;
  accept?: string;
  purpose: FilePurpose;
}) {
  const { t, tError } = useI18n();
  const ds = getDataSource();
  const id = useId();
  const upload = useAction((file: File) => ds.files.upload(file, file.name, purpose));
  const [tooLarge, setTooLarge] = useState(false);
  const problem = tooLarge ? tError("file_too_large") : upload.error ? tError(upload.error.code) : null;
  return (
    <div className="space-y-2">
      <Label htmlFor={id}>{label}</Label>
      {value ? (
        <div className="flex flex-wrap items-center gap-2">
          <FileChip file={value} />
          <button type="button" className="btn btn-ghost btn-sm min-h-9" onClick={() => onChange(null)}>
            {t("dealsCommon.removeFile")}
          </button>
        </div>
      ) : (
        <input
          id={id}
          type="file"
          accept={accept}
          className="file-input h-11 w-full"
          disabled={upload.pending}
          aria-invalid={!!problem}
          onChange={async (event) => {
            const file = event.target.files?.[0];
            event.target.value = "";
            if (!file) return;
            upload.clearError();
            if (file.size > MAX_FILE_BYTES) {
              setTooLarge(true);
              return;
            }
            setTooLarge(false);
            const stored = await upload.run(file);
            if (stored) onChange(stored);
          }}
        />
      )}
      {upload.pending && (
        <p role="status" className="text-sm text-base-content/70">
          {t("dealsCommon.uploading")}
        </p>
      )}
      {problem && (
        <p role="alert" className="text-sm text-error">
          {problem}
        </p>
      )}
    </div>
  );
}
