"use client";

import Link from "next/link";
import { useState } from "react";
import { FormError } from "@/components/FormBits";
import { EmptyState } from "@/components/layout/EmptyState";
import { PageContainer } from "@/components/layout/PageContainer";
import { PageHeader } from "@/components/layout/PageHeader";
import { BellIcon } from "@/components/shared/icons";
import { Pagination } from "@/components/shared/Pagination";
import { Button, buttonVariants } from "@/components/ui/button";
import { Card } from "@/components/ui/card";
import { useI18n } from "@/i18n/I18nProvider";
import { useAuth } from "@/lib/auth/AuthProvider";
import { getDataSource, isDataError, type Notification } from "@/lib/data";
import { useData } from "@/lib/data/hooks";
import { routes } from "@/lib/routes";
import { cn } from "@/lib/utils";
import { NotificationIcon, notificationAction, notificationDetail, notificationHref, notificationTitle } from "./notificationText";
import { formatCount, formatDateTime, relativeTime } from "./time";
import { announceUnreadChanged } from "./unread";

const PAGE_SIZE = 8;

/** The signed-in user's notifications (/notifications). */
export function NotificationsPage() {
  const { t, tError, locale } = useI18n();
  const { user } = useAuth();
  const ds = getDataSource();
  const [page, setPage] = useState(1);
  const [allDone, setAllDone] = useState(false);

  const list = useData(`notifications:${user?.id}:${page}`, () => ds.notifications.list({ page, pageSize: PAGE_SIZE }), [page]);
  const unread = useData(`notifications-unread:${user?.id}`, () => ds.notifications.unreadCount());
  // Plain state rather than `useAction`: that hook drops its "finished" update when the page is
  // hidden mid-action (opening a notice right after marking one), and the page's state is kept
  // for the way back, so the buttons would stay disabled.
  const [busy, setBusy] = useState(false);
  const [actionError, setActionError] = useState<string | null>(null);

  async function mark(change: () => Promise<void>, all: boolean) {
    setAllDone(false);
    setActionError(null);
    setBusy(true);
    try {
      await change();
      await Promise.all([list.reload(), unread.reload()]);
      announceUnreadChanged();
      setAllDone(all);
    } catch (reason) {
      setActionError(isDataError(reason) ? reason.code : "generic");
    } finally {
      setBusy(false);
    }
  }
  const onMarkAll = () => mark(() => ds.notifications.markAllRead(), true);
  const onMarkOne = (id: string) => mark(() => ds.notifications.markRead(id), false);

  const count = unread.data ?? 0;
  const items = list.data?.items ?? [];

  return (
    <PageContainer narrow>
      <PageHeader
        title={t("pages.notifications")}
        description={
          unread.data === undefined ? (
            <span className="skeleton inline-block h-5 w-24 align-middle" />
          ) : count === 0 ? (
            t("shellNotifications.unreadNone")
          ) : count === 1 ? (
            t("shellNotifications.unreadOne")
          ) : (
            t("shellNotifications.unreadMany", { count: formatCount(count, locale) })
          )
        }
        actions={
          <>
            <Button variant="ghost" size="sm" className="min-h-11" disabled={count === 0 || busy} onClick={() => void onMarkAll()}>
              {t("shellNotifications.markAll")}
            </Button>
            <Link href={routes.settings(locale) + "#email-notices"} className={buttonVariants({ variant: "outline", size: "sm", className: "min-h-11" })}>
              {t("shellNotifications.emailSettings")}
            </Link>
          </>
        }
      />

      <div aria-live="polite" className="empty:hidden">
        {allDone && !actionError && (
          <div role="status" className="alert alert-success alert-soft text-sm">
            {t("shellNotifications.markedAll")}
          </div>
        )}
        {actionError && <FormError message={tError(actionError)} />}
      </div>

      {list.loading ? (
        <Card padded={false} role="status" aria-label={t("common.loading")}>
          {[0, 1, 2, 3].map((i) => (
            <div key={i} className="flex items-center gap-3 border-b border-base-300 p-4 last:border-b-0">
              <div className="skeleton size-11 flex-none rounded-full" />
              <div className="flex flex-1 flex-col gap-2">
                <div className="skeleton h-4 w-2/3" />
                <div className="skeleton h-3 w-1/2" />
              </div>
            </div>
          ))}
        </Card>
      ) : list.error && !list.data ? (
        <div className="flex flex-col items-start gap-3">
          <FormError message={tError(list.error.code)} />
          <Button variant="outline" onClick={() => void list.reload()}>
            {t("shellCommon.retry")}
          </Button>
        </div>
      ) : items.length === 0 ? (
        <EmptyState icon={<BellIcon />} title={t("shellNotifications.emptyTitle")} description={t("shellNotifications.emptyBody")} />
      ) : (
        <Card padded={false}>
          <ul>
            {items.map((n) => (
              <NotificationRow key={n.id} notification={n} onOpen={() => void ds.notifications.markRead(n.id).then(announceUnreadChanged, () => undefined)} onMarkRead={() => void onMarkOne(n.id)} busy={busy} />
            ))}
          </ul>
        </Card>
      )}

      {list.data && list.data.pageCount > 1 && (
        <Pagination page={list.data.page} pageCount={list.data.pageCount} onPageChange={setPage} className="self-center" />
      )}

      <p className="text-sm text-base-content/70">{t("shellNotifications.footnote")}</p>
    </PageContainer>
  );
}

function NotificationRow({
  notification: n,
  onOpen,
  onMarkRead,
  busy,
}: {
  notification: Notification;
  onOpen: () => void;
  onMarkRead: () => void;
  busy: boolean;
}) {
  const { t, locale } = useI18n();
  const { user } = useAuth();
  const unread = !n.readAt;
  const detail = notificationDetail(n, t, locale, user?.role);
  const when = relativeTime(n.createdAt, locale);
  const whenText =
    when.kind === "now"
      ? t("shellNotifications.timeNow")
      : when.kind === "today"
        ? t("shellNotifications.timeToday")
        : when.kind === "yesterday"
          ? t("shellNotifications.timeYesterday")
          : when.text;

  return (
    <li className={cn("flex flex-wrap items-center gap-x-3 gap-y-2 border-b border-base-300 p-4 first:rounded-t-box last:rounded-b-box last:border-b-0", unread && "bg-primary/5")}>
      <NotificationIcon notification={n} />
      <div className="min-w-0 flex-1 basis-48">
        <p className={cn("leading-snug", unread && "font-semibold")}>
          {unread && <span className="sr-only">{t("shellNotifications.unreadLabel")} </span>}
          {notificationTitle(n, t, locale)}
        </p>
        {detail && (
          <p className="text-sm break-words text-base-content/70">
            {detail}
          </p>
        )}
        <time dateTime={n.createdAt} title={formatDateTime(n.createdAt, locale)} className="text-sm text-base-content/70 sm:hidden">
          {whenText}
        </time>
      </div>
      <time dateTime={n.createdAt} title={formatDateTime(n.createdAt, locale)} className="hidden flex-none text-sm whitespace-nowrap text-base-content/70 sm:block">
        {whenText}
      </time>
      <div className="ms-auto flex flex-none items-center gap-1">
        {unread && (
          <button type="button" className="btn btn-ghost btn-sm min-h-11 font-medium" disabled={busy} onClick={onMarkRead}>
            {t("shellNotifications.markRead")}
          </button>
        )}
        <Link
          href={notificationHref(n, locale)}
          onClick={onOpen}
          className={buttonVariants({ variant: unread ? "outline" : "ghost", size: "sm", className: "min-h-11" })}
        >
          {t(notificationAction(n))}
          <span className="sr-only">: {notificationTitle(n, t, locale)}</span>
        </Link>
      </div>
    </li>
  );
}
