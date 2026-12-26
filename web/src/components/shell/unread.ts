"use client";

import { useEffect } from "react";
import { getDataSource } from "@/lib/data";
import { useData, usePolling } from "@/lib/data/hooks";

const UNREAD_CHANGED = "wasla:unread-changed";

/** Call after marking notifications read, so the bell in the navigation counts again. */
export function announceUnreadChanged(): void {
  window.dispatchEvent(new Event(UNREAD_CHANGED));
}

/** The bell's unread count: read again when `refreshKey` changes or a page announces a change. */
export function useUnreadCount(userId: string | null | undefined, refreshKey: string): number {
  const { data, reload } = useData(userId ? `unread:${userId}` : null, () => getDataSource().notifications.unreadCount(), [userId, refreshKey]);
  useEffect(() => {
    if (!userId) return;
    const onChange = () => void reload();
    window.addEventListener(UNREAD_CHANGED, onChange);
    return () => window.removeEventListener(UNREAD_CHANGED, onChange);
    // `reload` is a new function on every render; the user id is what it depends on.
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [userId]);
  return data ?? 0;
}

const MESSAGES_READ = "wasla:messages-read";
const UNREAD_MESSAGES_POLL_MS = 60_000;

/** Call after a thread was read, so the Deals item in the navigation counts again. */
export function announceMessagesRead(): void {
  window.dispatchEvent(new Event(MESSAGES_READ));
}

/**
 * Unread messages across the user's deals, for the Deals item: read again when `refreshKey`
 * changes, a thread is read, the window regains focus, and every minute while the page is visible.
 */
export function useUnreadMessages(userId: string | null | undefined, refreshKey: string): number {
  const { data, reload } = useData(userId ? `unread-messages:${userId}` : null, () => getDataSource().messages.unreadTotal(), [userId, refreshKey]);
  usePolling(() => void reload(), UNREAD_MESSAGES_POLL_MS, !!userId);
  useEffect(() => {
    if (!userId) return;
    const onRead = () => void reload();
    window.addEventListener(MESSAGES_READ, onRead);
    return () => window.removeEventListener(MESSAGES_READ, onRead);
    // `reload` is a new function on every render; the user id is what it depends on.
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [userId]);
  return data ?? 0;
}
