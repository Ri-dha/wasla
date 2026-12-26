"use client";

import { useCallback, useEffect, useRef, useState } from "react";
import { getDataSource, isDataError, DataError, type Message, type MessagePage } from "@/lib/data";

interface Held {
  messages: Message[];
  /** There are messages older than the first one held. */
  hasEarlier: boolean;
}

export interface Thread extends Held {
  /** True until the first page has arrived. */
  loading: boolean;
  error: DataError | null;
  /** Reads the newest page and adds what is new. Resolves to the messages it added. */
  refresh: () => Promise<Message[]>;
  loadEarlier: () => Promise<void>;
  loadingEarlier: boolean;
}

const EMPTY: Held = { messages: [], hasEarlier: false };

function toDataError(reason: unknown): DataError {
  return isDataError(reason) ? reason : new DataError("not_implemented");
}

/**
 * A deal's thread as it grows: the newest page on mount, what a refresh adds, and earlier pages on
 * request. A refresh that finds nothing new changes nothing, so the page does not render again.
 */
export function useThread(dealId: string, enabled: boolean): Thread {
  const held = useRef<Held>(EMPTY);
  const [view, setView] = useState<Held>(EMPTY);
  const [loading, setLoading] = useState(enabled);
  const [loadingEarlier, setLoadingEarlier] = useState(false);
  const [error, setError] = useState<DataError | null>(null);
  const live = useRef(true);

  const add = (page: MessagePage, where: "newest" | "earlier"): Message[] => {
    const now = held.current;
    const known = new Set(now.messages.map((message) => message.id));
    const fresh = page.messages.filter((message) => !known.has(message.id));
    let next: Held;
    if (where === "earlier") next = { messages: [...fresh, ...now.messages], hasEarlier: page.hasMore };
    else if (now.messages.length === 0) next = { messages: page.messages, hasEarlier: page.hasMore };
    else if (fresh.length < page.messages.length) next = { messages: [...now.messages, ...fresh], hasEarlier: now.hasEarlier };
    // Nothing in common with what is held: more than a page arrived meanwhile, so start again from the newest.
    else next = { messages: page.messages, hasEarlier: page.hasMore };
    if (fresh.length === 0 && next.hasEarlier === now.hasEarlier) return [];
    held.current = next;
    setView(next);
    return fresh;
  };

  const refresh = useCallback(async () => {
    try {
      const page = await getDataSource().messages.list(dealId);
      if (!live.current) return [];
      setError(null);
      return add(page, "newest");
    } catch (reason) {
      if (live.current) setError(toDataError(reason));
      return [];
    } finally {
      if (live.current) setLoading(false);
    }
  }, [dealId]);

  const loadEarlier = useCallback(async () => {
    const first = held.current.messages[0];
    if (!first) return;
    setLoadingEarlier(true);
    try {
      const page = await getDataSource().messages.list(dealId, { before: first.id });
      if (!live.current) return;
      setError(null);
      add(page, "earlier");
    } catch (reason) {
      if (live.current) setError(toDataError(reason));
    } finally {
      if (live.current) setLoadingEarlier(false);
    }
  }, [dealId]);

  useEffect(() => {
    live.current = true;
    return () => {
      live.current = false;
    };
  }, []);

  return { ...view, loading, error, refresh, loadEarlier, loadingEarlier };
}
