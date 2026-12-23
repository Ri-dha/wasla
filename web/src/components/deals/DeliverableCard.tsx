"use client";

import { useEffect, useRef, useState } from "react";
import { CheckIcon, WarningIcon } from "@/components/shared/icons";
import { StatusBadge } from "@/components/shared/StatusBadge";
import { Button } from "@/components/ui/button";
import { Card } from "@/components/ui/card";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { useI18n } from "@/i18n/I18nProvider";
import { getDataSource, type DealDeliverable, type DealDetail, type FileRef } from "@/lib/data";
import { useAction } from "@/lib/data/hooks";
import { useFileUrl } from "@/lib/data/useFileUrl";
import { cn } from "@/lib/utils";
import { SUBMIT_ANCHOR, partyNames, useDealFormat } from "./format";
import { ErrorNote, FileUpload } from "./parts";

interface Props {
  deal: DealDetail;
  deliverable: DealDeliverable;
  /** The deal is active or in review, so work can move. */
  live: boolean;
  /** This card holds the submit form the Deals list links to. */
  anchor?: boolean;
  reload: () => Promise<void>;
  notify: (message: string) => void;
}

/** One deliverable: what was agreed, what was submitted, and the step the viewer can take. */
export function DeliverableCard(props: Props) {
  const { deal, deliverable, live } = props;
  const { t, locale } = useI18n();
  const format = useDealFormat();
  const names = partyNames(deal, locale);
  const isBrand = deal.viewerParty === "brand";
  const isCreator = deal.viewerParty === "creator";
  const open = deliverable.state === "todo" || deliverable.state === "changes_requested";
  const canReview = deliverable.can.approve;
  const canSubmit = deliverable.can.submit && open;
  const canReplace = deliverable.can.submit && deliverable.state === "submitted";
  const [replacing, setReplacing] = useState(false);

  return (
    <Card className={cn("gap-3.5", (canReview || canSubmit) && "border-primary")}>
      <div className="flex flex-wrap items-start justify-between gap-3">
        <div className="min-w-0">
          <h3 className="text-lg font-semibold">
            <bdi>{deliverable.title}</bdi>
          </h3>
          <p className="text-sm text-base-content/70">
            {t(`dealsCommon.platform_${deliverable.platform}`)} · {t(`dealsCommon.type_${deliverable.type}`)} ·{" "}
            {t("dealsWork.dueOn", { date: format.day(deliverable.dueDate) })}
            {deliverable.daysLate > 0 ? (
              <span className="font-medium text-error"> ({format.late(deliverable.daysLate)})</span>
            ) : (
              open && live && <span> ({format.relative(deliverable.dueDate)})</span>
            )}
            {deliverable.submittedAt && <> · {t("dealsWork.submittedOn", { date: format.day(deliverable.submittedAt) })}</>}
            {deliverable.approvedAt && <> · {t("dealsWork.approvedOn", { date: format.day(deliverable.approvedAt) })}</>}
          </p>
        </div>
        <span className="flex flex-wrap items-center gap-2">
          <StatusBadge kind="deliverable" state={deliverable.state} />
          {canReview && <span className="text-sm font-medium text-primary">{t("dealsWork.waitingForYou")}</span>}
        </span>
      </div>

      {deliverable.state === "changes_requested" && deliverable.changeNote && (
        <div role="note" className="alert alert-warning alert-soft text-base-content text-sm">
          <WarningIcon className="flex-none" />
          <span>
            <strong>{isBrand ? t("dealsWork.youAskedForChanges") : t("dealsWork.brandAskedForChanges", { name: names.brand })}</strong>{" "}
            <bdi className="whitespace-pre-wrap">{deliverable.changeNote}</bdi>
          </span>
        </div>
      )}

      {deliverable.postUrl && deliverable.state !== "todo" && <Submission deliverable={deliverable} />}

      {canReview && <ReviewForm {...props} />}
      {(canSubmit || (canReplace && replacing)) && <SubmitForm {...props} onDone={() => setReplacing(false)} />}

      {!canReview && !canSubmit && live && (
        <>
          {isCreator && deliverable.state === "submitted" && (
            <div className="flex flex-wrap items-center justify-between gap-2">
              <p className="text-sm text-base-content/70">{t("dealsWork.waitingForReview", { name: names.brand })}</p>
              {canReplace && !replacing && (
                <Button variant="outline" size="sm" onClick={() => setReplacing(true)}>
                  {t("dealsWork.replaceSubmission")}
                </Button>
              )}
            </div>
          )}
          {isBrand && open && <p className="text-sm text-base-content/70">{t("dealsWork.waitingForCreator", { name: names.creator })}</p>}
        </>
      )}
    </Card>
  );
}

function Submission({ deliverable }: { deliverable: DealDeliverable }) {
  const { t } = useI18n();
  const { postUrl, screenshot } = deliverable;
  const { url, error } = useFileUrl(screenshot);
  if (!postUrl) return null;
  return (
    <div className="flex flex-col gap-3 rounded-lg bg-base-200 p-3">
      <a href={postUrl} target="_blank" rel="noreferrer" dir="ltr" className="link min-h-6 text-start break-all link-primary">
        {postUrl.replace(/^https?:\/\//, "")}
      </a>
      {screenshot && !url && !error && <div role="status" aria-label={t("common.loading")} className="skeleton h-40 w-56" />}
      <ErrorNote error={error} />
      {screenshot &&
        url &&
        (screenshot.contentType.startsWith("image/") ? (
          <a href={url} target="_blank" rel="noreferrer" className="block w-fit">
            {/* A stored upload at an object or demo URL: next/image has nothing to optimise here. */}
            {/* eslint-disable-next-line @next/next/no-img-element */}
            <img src={url} alt={t("dealsWork.screenshotAlt")} className="max-h-56 rounded-lg border border-base-300 object-contain" />
          </a>
        ) : (
          <a href={url} target="_blank" rel="noreferrer" className="link text-sm">
            <bdi>{screenshot.name}</bdi>
          </a>
        ))}
    </div>
  );
}

/** The brand's side: approve, or ask for changes with a note while revisions are left. */
function ReviewForm({ deal, deliverable, reload, notify }: Props) {
  const { t, tError } = useI18n();
  const format = useDealFormat();
  const ds = getDataSource();
  const [note, setNote] = useState("");
  const [noteMissing, setNoteMissing] = useState(false);
  const approve = useAction(() => ds.deliverables.approve(deliverable.id));
  const request = useAction((text: string) => ds.deliverables.requestChanges(deliverable.id, text));
  const busy = approve.pending || request.pending;
  const noRevisions = !deliverable.can.requestChanges;
  const noteId = `note-${deliverable.id}`;

  return (
    <div className="flex flex-col gap-3">
      <div className="space-y-2">
        <Label htmlFor={noteId}>{t("dealsWork.noteLabel")}</Label>
        <textarea
          id={noteId}
          className="textarea w-full aria-invalid:textarea-error"
          rows={3}
          maxLength={1000}
          value={note}
          placeholder={t("dealsWork.notePlaceholder")}
          disabled={noRevisions}
          aria-invalid={noteMissing && !note.trim()}
          onChange={(event) => setNote(event.target.value)}
        />
        {noteMissing && !note.trim() && (
          <p role="alert" className="text-sm text-error">
            {tError("note_required")}
          </p>
        )}
      </div>
      <ErrorNote error={approve.error ?? request.error} />
      <div className="flex flex-wrap items-center justify-between gap-3">
        <span className={cn("text-sm", noRevisions ? "text-error" : "text-base-content/70")}>
          {noRevisions
            ? tError("revisions_exhausted")
            : t("dealsWork.revisionsLeft", { left: format.count(deal.revisionsLeft), total: format.count(deal.terms.revisions) })}
        </span>
        <div className="flex flex-wrap gap-2">
          <Button
            variant="outline"
            disabled={busy || noRevisions}
            onClick={async () => {
              approve.clearError();
              if (!note.trim()) {
                setNoteMissing(true);
                return;
              }
              if (await request.run(note)) {
                notify(t("dealsWork.changesRequestedToast"));
                await reload();
              }
            }}
          >
            {t("dealsWork.requestChanges")}
          </Button>
          <Button
            disabled={busy}
            onClick={async () => {
              request.clearError();
              if (await approve.run()) {
                notify(t("dealsWork.approvedToast"));
                await reload();
              }
            }}
          >
            <CheckIcon width={18} height={18} />
            {t("dealsWork.approve")}
          </Button>
        </div>
      </div>
    </div>
  );
}

/** The creator's side: the post link and an optional screenshot. */
function SubmitForm({ deliverable, anchor, reload, notify, onDone }: Props & { onDone: () => void }) {
  const { t } = useI18n();
  const ds = getDataSource();
  const [postUrl, setPostUrl] = useState(deliverable.postUrl ?? "");
  const [screenshot, setScreenshot] = useState<FileRef | null>(deliverable.screenshot);
  const [urlMissing, setUrlMissing] = useState(false);
  const submit = useAction((url: string, file: FileRef | null) => ds.deliverables.submit(deliverable.id, { postUrl: url, screenshot: file }));
  const urlId = `url-${deliverable.id}`;
  const badUrl = urlMissing || submit.error?.code === "validation";
  const form = useRef<HTMLFormElement>(null);

  // The Deals list links here; the form only exists once the deal has loaded, so the browser's own jump misses it.
  useEffect(() => {
    if (!anchor || window.location.hash !== `#${SUBMIT_ANCHOR}`) return;
    form.current?.scrollIntoView({ block: "center" });
    form.current?.querySelector("input")?.focus({ preventScroll: true });
  }, [anchor]);

  return (
    <form
      ref={form}
      id={anchor ? SUBMIT_ANCHOR : undefined}
      className="flex flex-col gap-3"
      noValidate
      onSubmit={async (event) => {
        event.preventDefault();
        const typed = postUrl.trim();
        if (!typed) {
          setUrlMissing(true);
          return;
        }
        const url = /^https?:\/\//i.test(typed) ? typed : `https://${typed}`;
        if (await submit.run(url, screenshot)) {
          notify(t("dealsWork.submittedToast"));
          onDone();
          await reload();
        }
      }}
    >
      <div className="space-y-2">
        <Label htmlFor={urlId}>{t("dealsWork.postLink")}</Label>
        <Input
          id={urlId}
          type="url"
          inputMode="url"
          dir="ltr"
          value={postUrl}
          placeholder="https://"
          aria-invalid={badUrl}
          onChange={(event) => {
            setPostUrl(event.target.value);
            setUrlMissing(false);
            submit.clearError();
          }}
        />
        {badUrl && (
          <p role="alert" className="text-sm text-error">
            {t("dealsWork.postLinkInvalid", { platform: t(`dealsCommon.platform_${deliverable.platform}`) })}
          </p>
        )}
      </div>
      <FileUpload label={t("dealsWork.screenshotLabel")} value={screenshot} onChange={setScreenshot} purpose="DELIVERABLE_SCREENSHOT" accept="image/png,image/jpeg" />
      {submit.error && submit.error.code !== "validation" && <ErrorNote error={submit.error} />}
      <div className="flex justify-end">
        <Button type="submit" disabled={submit.pending}>
          {deliverable.state === "todo" ? t("dealsWork.submit") : t("dealsWork.submitAgain")}
        </Button>
      </div>
    </form>
  );
}
