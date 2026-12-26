"use client";

import { useCallback, useEffect, useRef, useState, type DependencyList } from "react";
import { DataError, isDataError } from "./source";

export interface DataState<T> {
  /** True until the first result, and again whenever `key` changes. */
  loading: boolean;
  /** The last result; kept while a reload is running. */
  data: T | undefined;
  error: DataError | null;
  /** Runs the loader again, keeping the current data on screen meanwhile. */
  reload: () => Promise<void>;
}

function toDataError(reason: unknown): DataError {
  if (isDataError(reason)) return reason;
  const error = new DataError("not_implemented");
  error.message = reason instanceof Error ? reason.message : String(reason);
  return error;
}

/**
 * Loads data for a page: `useData("deal:" + id, () => ds.deals.get(id), [id])`.
 * `key` names what is loaded; when it or `deps` change the loader runs again. Pass `null` as the
 * key to wait (for example until the user is known).
 */
export function useData<T>(key: string | null, loader: () => Promise<T>, deps: DependencyList = []): DataState<T> {
  const [state, setState] = useState<{ key: string | null; data: T | undefined; error: DataError | null; loading: boolean }>({
    key,
    data: undefined,
    error: null,
    loading: key !== null,
  });
  const loaderRef = useRef(loader);
  useEffect(() => {
    loaderRef.current = loader;
  });
  // Only the newest request may write its result.
  const latest = useRef(0);

  const run = useCallback(
    async (isLive: () => boolean = () => true) => {
      if (key === null) return;
      const ticket = ++latest.current;
      const current = () => ticket === latest.current && isLive();
      try {
        const data = await loaderRef.current();
        if (current()) setState({ key, data, error: null, loading: false });
      } catch (reason) {
        if (current()) setState((previous) => ({ key, data: previous.key === key ? previous.data : undefined, error: toDataError(reason), loading: false }));
      }
    },
    [key],
  );

  useEffect(() => {
    let live = true;
    void run(() => live);
    return () => {
      live = false;
    };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [run, ...deps]);

  // A different key means different data: do not show the old one while the new one loads.
  const current = state.key === key;
  return {
    loading: key !== null && (!current || state.loading),
    data: current ? state.data : undefined,
    error: current ? state.error : null,
    reload: () => run(),
  };
}

export interface ActionState<A extends unknown[], R> {
  pending: boolean;
  error: DataError | null;
  /** Runs the action. Resolves to its result, or `undefined` if it failed (see `error`). */
  run: (...args: A) => Promise<R | undefined>;
  clearError: () => void;
}

/** Wraps a change: `const approve = useAction((id: string) => ds.deliverables.approve(id))`. */
export function useAction<A extends unknown[], R>(fn: (...args: A) => Promise<R>): ActionState<A, R> {
  const [pending, setPending] = useState(false);
  const [error, setError] = useState<DataError | null>(null);
  const fnRef = useRef(fn);
  useEffect(() => {
    fnRef.current = fn;
  });
  const run = useCallback(async (...args: A) => {
    setPending(true);
    setError(null);
    try {
      return await fnRef.current(...args);
    } catch (reason) {
      setError(toDataError(reason));
      return undefined;
    } finally {
      // Always clear `pending`, even if the page was hidden meanwhile: Next keeps a page's state
      // when the user navigates away and back, so a skipped update would leave the button disabled.
      setPending(false);
    }
  }, []);

  const clearError = useCallback(() => setError(null), []);
  return { pending, error, run, clearError };
}

/**
 * Runs `refresh` every `intervalMs` while the page is visible, and at once when the window regains
 * focus or the page is shown again. A hidden page does not poll.
 */
export function usePolling(refresh: () => void, intervalMs: number, enabled = true): void {
  const refreshRef = useRef(refresh);
  useEffect(() => {
    refreshRef.current = refresh;
  });
  useEffect(() => {
    if (!enabled) return;
    let timer: number | undefined;
    let last = 0;
    const run = () => {
      // Focus and visibility often change together: one refresh is enough.
      if (Date.now() - last < 1000) return;
      last = Date.now();
      refreshRef.current();
    };
    const start = () => {
      if (timer === undefined) timer = window.setInterval(run, intervalMs);
    };
    const stop = () => {
      window.clearInterval(timer);
      timer = undefined;
    };
    const onVisibility = () => {
      if (document.visibilityState === "visible") {
        run();
        start();
      } else stop();
    };
    if (document.visibilityState === "visible") start();
    document.addEventListener("visibilitychange", onVisibility);
    window.addEventListener("focus", run);
    return () => {
      stop();
      document.removeEventListener("visibilitychange", onVisibility);
      window.removeEventListener("focus", run);
    };
  }, [intervalMs, enabled]);
}
