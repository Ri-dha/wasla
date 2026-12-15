"use client";

import { useEffect } from "react";
import { getDataSource } from "@/lib/data";
import { useData } from "@/lib/data/hooks";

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
