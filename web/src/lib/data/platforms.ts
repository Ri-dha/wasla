"use client";

import { useSyncExternalStore } from "react";
import { getDataSource } from "./index";
import type { ConnectablePlatform, Platform } from "./types";

/**
 * Which platforms a creator can connect, and so whether the site shows numbers read from connected
 * accounts at all (THE-24). The API says which; with none, pages hide the connect section, the
 * profile stats, the platform, follower and engagement filters, sorts and columns, the follower
 * cards, the platform connections table and, in reports, every number read from a post. The demo
 * always has all three.
 */
export interface CreatorStatsSupport {
  /** False until the API has answered; nothing that depends on stats should load before. */
  ready: boolean;
  /** At least one platform can be connected. */
  on: boolean;
  platforms: ConnectablePlatform[];
}

const DEMO = process.env.NEXT_PUBLIC_WASLA_DEMO === "true";
const ALL: Platform[] = ["instagram", "tiktok", "youtube"];
const WAITING: CreatorStatsSupport = { ready: false, on: false, platforms: [] };
const NONE: CreatorStatsSupport = { ready: true, on: false, platforms: [] };
const IN_DEMO: CreatorStatsSupport = { ready: true, on: true, platforms: ALL.map((platform) => ({ platform, simulated: false })) };

let state: CreatorStatsSupport = DEMO ? IN_DEMO : WAITING;
let asked = false;
const listeners = new Set<() => void>();

function set(next: CreatorStatsSupport) {
  state = next;
  listeners.forEach((listener) => listener());
}

async function ask() {
  try {
    const platforms = await getDataSource().social.platforms();
    set({ ready: true, on: platforms.length > 0, platforms });
  } catch {
    // An API that cannot say is treated as one with no platform; the next page that reads this asks again.
    set(NONE);
    asked = false;
  }
}

/** Listens for the answer, asking the API on the first call. Returns how to stop listening. */
export function watchCreatorStats(listener: () => void): () => void {
  listeners.add(listener);
  if (!DEMO && !asked) {
    asked = true;
    void ask();
  }
  return () => {
    listeners.delete(listener);
  };
}

export function currentCreatorStats(): CreatorStatsSupport {
  return state;
}

export function useCreatorStats(): CreatorStatsSupport {
  return useSyncExternalStore(
    watchCreatorStats,
    currentCreatorStats,
    () => (DEMO ? IN_DEMO : WAITING),
  );
}

/**
 * Whether a report shows the numbers read from posts (views, likes, comments, engagement per
 * post, cost per 1,000 views): when one of `platforms` can be connected, or, with none named,
 * when any platform can. Posts are read through the same adapters accounts are (THE-39).
 */
export function showsPostNumbers(support: CreatorStatsSupport, platforms?: Platform[]): boolean {
  if (!platforms || platforms.length === 0) return support.on;
  return support.platforms.some((entry) => platforms.includes(entry.platform));
}

/** For tests: forget the answer, so the next reader asks again. */
export function resetCreatorStats(): void {
  state = DEMO ? IN_DEMO : WAITING;
  asked = false;
}
