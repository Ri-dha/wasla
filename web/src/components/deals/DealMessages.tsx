"use client";

import { Fragment, useEffect, useRef, useState } from "react";
import { EmptyState } from "@/components/layout/EmptyState";
import { CheckIcon, FileIcon } from "@/components/shared/icons";
import { InitialsAvatar } from "@/components/shared/InitialsAvatar";
import { Button } from "@/components/ui/button";
import { Card } from "@/components/ui/card";
import { useI18n } from "@/i18n/I18nProvider";
import { formatIqd } from "@/lib/money";
import { getDataSource, hasMessages, textOf, type DealDetail, type FileRef, type Message } from "@/lib/data";
import { useAction, useData } from "@/lib/data/hooks";
import { cn } from "@/lib/utils";
import { DealShell, type DealContext } from "./DealShell";
import { MAX_FILE_BYTES, useDealFormat } from "./format";
import { ErrorNote, FileChip } from "./parts";

/** A deal's messages tab (/deals/[id]/messages). */
export function DealMessages({ dealId }: { dealId: string }) {
  return (
    <DealShell dealId={dealId} active="messages">
      {(context) => (hasMessages ? <MessagesBody {...context} /> : <NotAvailable />)}
    </DealShell>
  );
}

function NotAvailable() {
  const { t, tError } = useI18n();
  return <EmptyState icon={<FileIcon />} title={t("pages.dealMessages")} description={tError("not_implemented")} />;
}

function MessagesBody({ deal }: DealContext) {
  const { t } = useI18n();
  const ds = getDataSource();
  const dealId = deal.deal.id;
  const { data: messages, loading, error, reload } = useData(`messages:${dealId}`, () => ds.messages.list(dealId), [dealId]);
  const format = useDealFormat();
  const box = useRef<HTMLDivElement>(null);
  const count = messages?.length ?? 0;

  // Keep the newest message in view: on first load and whenever one is added.
  useEffect(() => {
    const element = box.current;
    if (element) element.scrollTop = element.scrollHeight;
  }, [count]);

  const days: { day: string; items: Message[] }[] = [];
  for (const message of messages ?? []) {
    const day = message.createdAt.slice(0, 10);
    const last = days[days.length - 1];
    if (last?.day === day) last.items.push(message);
    else days.push({ day, items: [message] });
  }

  return (
    <>
      <Card padded={false} className="w-full max-w-[860px] self-center">
        <div ref={box} className="flex max-h-[55vh] min-h-48 flex-col gap-1 overflow-y-auto p-4 sm:p-6" tabIndex={0} role="log" aria-label={t("pages.dealMessages")}>
          {!messages && loading && (
            <div role="status" aria-label={t("common.loading")} className="flex flex-col gap-4">
              <div className="skeleton h-14 w-2/3" />
              <div className="skeleton h-14 w-1/2 self-end" />
              <div className="skeleton h-14 w-2/3" />
            </div>
          )}
          <ErrorNote error={error} />
          {messages && messages.length === 0 && <p className="py-8 text-center text-base-content/70">{t("dealsMessages.empty")}</p>}
          {days.map((group) => (
            <Fragment key={group.day}>
              <div className="divider text-sm text-base-content/70">{format.dayLong(group.day)}</div>
              {group.items.map((message) =>
                message.kind === "system" ? <SystemLine key={message.id} message={message} /> : <Bubble key={message.id} message={message} deal={deal} />,
              )}
            </Fragment>
          ))}
        </div>
        {deal.can.sendMessage ? (
          <Composer dealId={dealId} onSent={reload} />
        ) : (
          <p className="border-t border-base-300 p-4 text-center text-sm text-base-content/70">
            {deal.viewerParty === null ? t("dealsMessages.closedAdmin") : t("dealsMessages.closedCancelled")}
          </p>
        )}
      </Card>
      <p className="text-center text-sm text-base-content/70">{t("dealsMessages.systemNote")}</p>
    </>
  );
}

function Bubble({ message, deal }: { message: Message; deal: DealDetail }) {
  const { t, locale } = useI18n();
  const format = useDealFormat();
  // An admin reading the thread sees it as the brand does: the brand at the end side.
  const mine = message.authorParty !== null && message.authorParty === (deal.viewerParty ?? "brand");
  const body = textOf(message, "body", locale);
  return (
    <div className={cn("chat", mine ? "chat-end" : "chat-start")}>
      <div className="chat-image">
        <InitialsAvatar name={message.authorName} shape={message.authorParty === "creator" ? "person" : "brand"} size="sm" />
      </div>
      <div className="chat-header items-baseline gap-2">
        <bdi>{message.authorName}</bdi>
        {message.authorParty === "admin" && <span className="badge badge-neutral badge-sm">{t("dealsMessages.admin")}</span>}
        <time dateTime={message.createdAt} className="text-xs text-base-content/70">
          {format.time(message.createdAt)}
        </time>
      </div>
      <div className={cn("chat-bubble max-w-[min(85%,34rem)] break-words whitespace-pre-wrap", mine && "chat-bubble-primary")}>
        {body && <p dir="auto">{body}</p>}
        {message.attachments.length > 0 && (
          <span className={cn("flex flex-col items-start gap-1.5", body && "mt-2")}>
            {message.attachments.map((file) => (
              <FileChip key={file.id} file={file} className="bg-base-100" />
            ))}
          </span>
        )}
      </div>
    </div>
  );
}

/** A change to terms, deliverables or payments, written from its structured record. */
function SystemLine({ message }: { message: Message }) {
  const { t, locale } = useI18n();
  const format = useDealFormat();
  if (!message.system) return null;
  const { event, params } = message.system;
  // Names and titles keep their own direction inside the sentence (a Latin name in an Arabic line).
  const isolate = (text: string | number) => `\u2068${text}\u2069`;
  const values: Record<string, string | number> = { ...params };
  if (params.actor !== undefined) values.actor = isolate(params.actor);
  if (params.title !== undefined) values.title = isolate(params.title);
  if (typeof params.version === "number") values.version = format.count(params.version);
  if (typeof params.sequence === "number") values.sequence = format.count(params.sequence);
  if (typeof params.amount === "number") values.amount = isolate(formatIqd(params.amount, locale));
  const text =
    event === "dispute_settled"
      ? t(`dealsMessages.settled_${params.outcome as "return_to_active" | "complete" | "cancel"}`)
      : t(`dealsMessages.sys_${event}`, values);
  const money = event.startsWith("payment") || event === "deal_completed";
  return (
    <div className="flex items-start justify-center gap-2 px-2 py-2 text-center text-sm text-base-content/70">
      {money || event.includes("approved") || event.includes("submitted") ? (
        <CheckIcon width={16} height={16} className="mt-0.5 flex-none" />
      ) : (
        <FileIcon width={16} height={16} className="mt-0.5 flex-none" />
      )}
      <span>
        <bdi>{text}</bdi>
        {event === "dispute_settled" && params.note ? (
          <>
            {" "}
            <bdi>{String(params.note)}</bdi>
          </>
        ) : null}
        {" · "}
        <time dateTime={message.createdAt}>{format.dayTime(message.createdAt)}</time>
      </span>
    </div>
  );
}

function Composer({ dealId, onSent }: { dealId: string; onSent: () => Promise<void> }) {
  const { t, tError } = useI18n();
  const ds = getDataSource();
  const [body, setBody] = useState("");
  const [attachments, setAttachments] = useState<FileRef[]>([]);
  const [tooLarge, setTooLarge] = useState(false);
  const fileInput = useRef<HTMLInputElement>(null);
  const upload = useAction(async (files: File[]) => {
    const stored: FileRef[] = [];
    for (const file of files) stored.push(await ds.files.upload(file, file.name, "MESSAGE_ATTACHMENT"));
    return stored;
  });
  const send = useAction((text: string, files: FileRef[]) => ds.messages.send(dealId, { body: text, attachments: files }));
  const empty = !body.trim() && attachments.length === 0;

  const submit = async () => {
    if (empty || send.pending || upload.pending) return;
    if (await send.run(body, attachments)) {
      setBody("");
      setAttachments([]);
      setTooLarge(false);
      await onSent();
    }
  };

  return (
    <form
      className="flex flex-col gap-2 border-t border-base-300 p-3 sm:p-4"
      onSubmit={(event) => {
        event.preventDefault();
        void submit();
      }}
    >
      {attachments.length > 0 && (
        <ul className="flex flex-wrap gap-2">
          {attachments.map((file) => (
            <li key={file.id} className="flex max-w-full items-center gap-1">
              <FileChip file={file} />
              <button
                type="button"
                className="btn btn-square btn-ghost btn-sm min-h-9 min-w-9"
                aria-label={t("dealsMessages.removeAttachment", { name: file.name })}
                onClick={() => setAttachments((current) => current.filter((item) => item.id !== file.id))}
              >
                <span aria-hidden="true">×</span>
              </button>
            </li>
          ))}
        </ul>
      )}
      {upload.pending && (
        <p role="status" className="text-sm text-base-content/70">
          {t("dealsCommon.uploading")}
        </p>
      )}
      {tooLarge && (
        <p role="alert" className="text-sm text-error">
          {tError("file_too_large")} {t("dealsMessages.maxSize")}
        </p>
      )}
      <ErrorNote error={upload.error ?? send.error} />
      <div className="flex items-end gap-2">
        <input
          ref={fileInput}
          type="file"
          multiple
          className="hidden"
          tabIndex={-1}
          aria-hidden="true"
          onChange={async (event) => {
            const files = Array.from(event.target.files ?? []);
            event.target.value = "";
            if (files.length === 0) return;
            const fits = files.filter((file) => file.size <= MAX_FILE_BYTES);
            setTooLarge(fits.length < files.length);
            if (fits.length === 0) return;
            const stored = await upload.run(fits);
            if (stored) setAttachments((current) => [...current, ...stored]);
          }}
        />
        <button
          type="button"
          className="btn btn-square btn-ghost min-h-11 min-w-11"
          aria-label={t("dealsMessages.attach")}
          title={t("dealsMessages.attach")}
          disabled={upload.pending}
          onClick={() => fileInput.current?.click()}
        >
          <PaperclipIcon />
        </button>
        <textarea
          className="textarea min-h-11 flex-1"
          rows={body.includes("\n") ? 3 : 1}
          value={body}
          dir="auto"
          placeholder={t("dealsMessages.placeholder")}
          aria-label={t("dealsMessages.messageLabel")}
          aria-describedby="composer-hint"
          onChange={(event) => {
            setBody(event.target.value);
            send.clearError();
          }}
          onKeyDown={(event) => {
            // Enter sends; Shift+Enter adds a line. Leave Enter alone while an input method is composing.
            if (event.key === "Enter" && !event.shiftKey && !event.nativeEvent.isComposing) {
              event.preventDefault();
              void submit();
            }
          }}
        />
        <Button type="submit" disabled={empty || send.pending || upload.pending}>
          {t("dealsMessages.send")}
        </Button>
      </div>
      <p id="composer-hint" className="text-xs text-base-content/70">
        {t("dealsMessages.hint")}
      </p>
    </form>
  );
}

function PaperclipIcon() {
  return (
    <svg aria-hidden="true" width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round">
      <path d="m21 12-8.5 8.5a5.5 5.5 0 0 1-7.8-7.8l9-9a3.7 3.7 0 0 1 5.2 5.2l-9 9a1.8 1.8 0 0 1-2.6-2.6L15.5 7" />
    </svg>
  );
}
