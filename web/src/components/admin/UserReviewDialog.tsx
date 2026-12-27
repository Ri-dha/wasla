"use client";

import { useEffect, useId, useRef, useState } from "react";
import { useFormat } from "@/components/reports/format";
import { FileIcon } from "@/components/shared/icons";
import { InitialsAvatar } from "@/components/shared/InitialsAvatar";
import { StatusBadge } from "@/components/shared/StatusBadge";
import { Button } from "@/components/ui/button";
import { useI18n } from "@/i18n/I18nProvider";
import { getDataSource, type AccountDocument, type AdminUserRow } from "@/lib/data";
import { useAction, useData } from "@/lib/data/hooks";
import { useFileUrl } from "@/lib/data/useFileUrl";
import { AccountStatus, ErrorAlert, ROLE_LABEL, SuccessAlert } from "./adminBits";
import { HistoryPanel } from "./HistoryPanel";

/** What the dialog should open ready to confirm; null just shows the account. */
export type ReviewIntent = "suspend" | "lift" | null;
type Step = "reject" | "suspend" | "lift" | null;
type Done = "verified" | "rejected" | "suspended" | "lifted" | null;

/** One account for the admin: its details, its sign-up document, and verify, reject, suspend and lift. */
export function UserReviewDialog({
  userId,
  intent,
  onClose,
  onChanged,
}: {
  userId: string;
  intent: ReviewIntent;
  onClose: () => void;
  /** Called after any change, so the table behind can reload. */
  onChanged: () => void;
}) {
  const { t } = useI18n();
  const ds = getDataSource();
  const titleId = useId();
  const dialog = useRef<HTMLDialogElement>(null);
  useEffect(() => {
    const element = dialog.current;
    if (element && !element.open) element.showModal();
  }, []);

  const account = useData(
    `admin-user:${userId}`,
    async () => {
      const row = await ds.admin.getUser(userId);
      return { row, document: row.document };
    },
    [userId],
  );

  return (
    <dialog ref={dialog} className="modal" aria-labelledby={titleId} onClose={onClose}>
      <div className="modal-box flex max-h-[92dvh] w-11/12 max-w-2xl flex-col gap-4 [&>*]:shrink-0">
        <div className="flex items-start justify-between gap-3">
          <h2 id={titleId} className="text-xl font-semibold">
            {account.data ? account.data.row.name : t("adminUsers.dialogTitle")}
          </h2>
          <form method="dialog">
            <button className="btn btn-circle min-h-11 min-w-11 btn-ghost" aria-label={t("adminUsers.close")}>
              <span aria-hidden="true">✕</span>
            </button>
          </form>
        </div>
        {account.error && !account.data ? (
          <ErrorAlert error={account.error} />
        ) : !account.data ? (
          <div role="status" aria-label={t("common.loading")} className="h-64 w-full skeleton" />
        ) : (
          <ReviewBody
            row={account.data.row}
            document={account.data.document}
            intent={intent}
            onChanged={() => {
              void account.reload();
              onChanged();
            }}
          />
        )}
      </div>
      <form method="dialog" className="modal-backdrop">
        <button tabIndex={-1}>{t("adminUsers.close")}</button>
      </form>
    </dialog>
  );
}

function ReviewBody({ row, document, intent, onChanged }: { row: AdminUserRow; document: AccountDocument | null; intent: ReviewIntent; onChanged: () => void }) {
  const { t } = useI18n();
  const format = useFormat();
  const ds = getDataSource();
  const { user } = row;
  const noteId = useId();
  const [step, setStep] = useState<Step>(intent);
  const [note, setNote] = useState("");
  const [noteMissing, setNoteMissing] = useState(false);
  const [done, setDone] = useState<Done>(null);
  const [changes, setChanges] = useState(0);

  const approve = useAction(() => ds.admin.approveDocument(user.id));
  const reject = useAction((reason: string) => ds.admin.rejectDocument(user.id, reason));
  const suspend = useAction(() => ds.admin.suspendUser(user.id));
  const lift = useAction(() => ds.admin.liftSuspension(user.id));
  const pending = approve.pending || reject.pending || suspend.pending || lift.pending;
  const error = approve.error ?? reject.error ?? suspend.error ?? lift.error;

  const finish = (result: unknown, outcome: Done) => {
    if (result === undefined) return;
    setStep(null);
    setNote("");
    setDone(outcome);
    setChanges((n) => n + 1);
    onChanged();
  };
  const start = (next: Step) => {
    for (const action of [approve, reject, suspend, lift]) action.clearError();
    setDone(null);
    setNoteMissing(false);
    setStep(next);
  };

  const canSuspend = user.role !== "ADMIN" && user.status === "active";
  const canLift = user.status === "suspended";
  // A step that no longer applies (the account changed under it) is not shown.
  const shown: Step = (step === "suspend" && !canSuspend) || (step === "lift" && !canLift) || (step === "reject" && document?.decision === "rejected") ? null : step;
  const doneText = { verified: t("adminUsers.doneVerified"), rejected: t("adminUsers.doneRejected"), suspended: t("adminUsers.doneSuspended"), lifted: t("adminUsers.doneLifted") };

  return (
    <>
      <div className="flex flex-wrap items-center gap-3">
        <InitialsAvatar name={row.name} shape={user.role === "BRAND" ? "brand" : "person"} />
        <div className="min-w-0 flex-1">
          <bdi dir="ltr" className="block truncate">
            {user.email}
          </bdi>
          <span className="text-sm text-base-content/70">{t(ROLE_LABEL[user.role])}</span>
        </div>
        <AccountStatus row={row} />
      </div>
      <dl className="grid grid-cols-[max-content_1fr] gap-x-6 gap-y-2 text-sm">
        <dt className="text-base-content/70">{t("adminUsers.colJoined")}</dt>
        <dd>{format.dayYear(user.createdAt)}</dd>
        <dt className="text-base-content/70">{t("adminUsers.detailEmail")}</dt>
        <dd>{user.emailVerified ? t("adminUsers.emailVerified") : t("adminUsers.emailUnverified")}</dd>
        {row.hasConnectedAccount !== null && (
          <>
            <dt className="text-base-content/70">{t("adminUsers.detailAccounts")}</dt>
            <dd>{row.hasConnectedAccount ? t("adminUsers.accountsConnected") : t("adminUsers.accountsNone")}</dd>
          </>
        )}
        {user.role !== "ADMIN" && (
          <>
            <dt className="text-base-content/70">{t("adminUsers.detailReview")}</dt>
            <dd>
              <StatusBadge kind="review" state={user.reviewStatus} size="sm" />
            </dd>
          </>
        )}
      </dl>

      {user.role !== "ADMIN" && (
        <section className="flex flex-col gap-3 border-t border-base-300 pt-4">
          <h3 className="font-semibold">{t("adminUsers.documentTitle")}</h3>
          {!document ? (
            <p className="text-base-content/70">{t("adminUsers.documentMissing")}</p>
          ) : (
            <>
              <div className="flex flex-wrap items-center gap-x-3 gap-y-1 text-sm">
                <span className="font-medium">{document.kind === "TRADE_LICENCE" ? t("adminUsers.kindLicence") : t("adminUsers.kindId")}</span>
                <StatusBadge kind="review" state={document.decision} size="sm" />
                <span className="text-base-content/70">{t("adminUsers.uploaded", { when: format.dayYear(document.uploadedAt) })}</span>
                {document.decidedAt && <span className="text-base-content/70">{t("adminUsers.decided", { when: format.dayYear(document.decidedAt) })}</span>}
              </div>
              {document.decision === "rejected" && document.note && (
                <p className="rounded-box bg-error/10 px-3 py-2 text-sm">
                  <span className="font-medium">{t("adminUsers.rejectionNote")}</span> {document.note}
                </p>
              )}
              <DocumentPreview document={document} />
            </>
          )}
        </section>
      )}

      {done && <SuccessAlert>{doneText[done]}</SuccessAlert>}
      {error && <ErrorAlert error={error} />}

      {shown === "reject" && document && (
        <form
          className="flex flex-col gap-3 rounded-box border border-base-300 p-4"
          onSubmit={async (event) => {
            event.preventDefault();
            if (!note.trim()) return setNoteMissing(true);
            finish(await reject.run(note), "rejected");
          }}
        >
          <label htmlFor={noteId} className="font-medium">
            {t("adminUsers.rejectNoteLabel")}
          </label>
          <textarea
            id={noteId}
            className="textarea w-full aria-invalid:textarea-error"
            rows={3}
            aria-required="true"
            placeholder={t("adminUsers.rejectNotePlaceholder")}
            value={note}
            aria-invalid={noteMissing}
            onChange={(event) => {
              setNote(event.target.value);
              setNoteMissing(false);
            }}
          />
          {noteMissing && (
            <p role="alert" className="text-sm text-error">
              {t("adminUsers.rejectNoteRequired")}
            </p>
          )}
          <div className="flex flex-wrap justify-end gap-2">
            <Button variant="ghost" onClick={() => start(null)} disabled={pending}>
              {t("adminUsers.cancel")}
            </Button>
            <Button type="submit" variant="danger" disabled={pending}>
              {t("adminUsers.rejectConfirm")}
            </Button>
          </div>
        </form>
      )}
      {(shown === "suspend" || shown === "lift") && (
        <div className="flex flex-col gap-3 rounded-box border border-base-300 p-4">
          <p className="font-medium">{shown === "suspend" ? t("adminUsers.suspendQuestion", { name: row.name }) : t("adminUsers.liftQuestion", { name: row.name })}</p>
          <p className="text-sm text-base-content/70">{shown === "suspend" ? t("adminUsers.suspendEffect") : t("adminUsers.liftEffect")}</p>
          <div className="flex flex-wrap justify-end gap-2">
            <Button variant="ghost" onClick={() => start(null)} disabled={pending}>
              {t("adminUsers.cancel")}
            </Button>
            {shown === "suspend" ? (
              <Button variant="danger" disabled={pending} onClick={async () => finish(await suspend.run(), "suspended")}>
                {t("adminUsers.suspendConfirm")}
              </Button>
            ) : (
              <Button disabled={pending} onClick={async () => finish(await lift.run(), "lifted")}>
                {t("adminUsers.liftConfirm")}
              </Button>
            )}
          </div>
        </div>
      )}

      {shown === null && user.role !== "ADMIN" && (
        <div className="flex flex-wrap items-center justify-end gap-2 border-t border-base-300 pt-4">
          {canSuspend && (
            <Button variant="ghost" className="me-auto" onClick={() => start("suspend")} disabled={pending}>
              {t("adminUsers.suspend")}
            </Button>
          )}
          {canLift && (
            <Button variant="outline" className="me-auto" onClick={() => start("lift")} disabled={pending}>
              {t("adminUsers.lift")}
            </Button>
          )}
          {document && document.decision !== "rejected" && (
            <Button variant="outline" onClick={() => start("reject")} disabled={pending}>
              {t("adminUsers.reject")}
            </Button>
          )}
          {document && document.decision !== "approved" && (
            <Button
              disabled={pending}
              onClick={async () => {
                start(null);
                finish(await approve.run(), "verified");
              }}
            >
              {t("adminUsers.verify")}
            </Button>
          )}
        </div>
      )}
      <HistoryPanel subject="user" id={user.id} refresh={changes} bare />
    </>
  );
}

/** The document itself: an image inline, a PDF in a frame, anything else as a link. Always with a link to open it in a new tab. */
function DocumentPreview({ document }: { document: AccountDocument }) {
  const { t } = useI18n();
  const { file } = document;
  const isImage = file.contentType.startsWith("image/");
  const isPdf = file.contentType === "application/pdf" || file.name.toLowerCase().endsWith(".pdf");
  const { url, error } = useFileUrl(file);
  if (error) return <ErrorAlert error={error} />;
  if (!url) return <div role="status" aria-label={t("common.loading")} className="h-80 w-full skeleton" />;
  return (
    <div className="flex flex-col gap-2">
      {isImage ? (
        // eslint-disable-next-line @next/next/no-img-element -- an uploaded file behind an object URL; the image optimiser cannot fetch it
        <img src={url} alt={t("adminUsers.documentAlt", { name: file.name })} className="max-h-96 w-full rounded-box border border-base-300 object-contain" />
      ) : isPdf ? (
        <object data={`${url}#view=FitH&navpanes=0`} type="application/pdf" aria-label={t("adminUsers.documentAlt", { name: file.name })} className="h-80 w-full rounded-box border border-base-300 bg-base-200">
          <p className="p-4 text-sm text-base-content/70">{t("adminUsers.documentNoPreview")}</p>
        </object>
      ) : (
        <p className="text-sm text-base-content/70">{t("adminUsers.documentNoPreview")}</p>
      )}
      <a href={url} target="_blank" rel="noopener noreferrer" className="inline-flex min-h-11 items-center gap-2 self-start link link-primary">
        <FileIcon className="flex-none" />
        <span>
          {t("adminUsers.documentOpen")} <bdi dir="ltr">({file.name})</bdi>
        </span>
      </a>
    </div>
  );
}
