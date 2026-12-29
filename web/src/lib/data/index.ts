import { apiSource } from "./apiSource";
import type { DataSource } from "./source";

/** True when the site runs on the in-memory demo data instead of the API. */
export const isDemoMode = process.env.NEXT_PUBLIC_WASLA_DEMO === "true";

/**
 * Whether posts come with their own numbers (views, likes, engagement per post, cost per 1,000
 * views). Only the demo has them until the platform adapters read posts (THE-26 to THE-28);
 * without them the reports hide every column, tile, chart and table built on them. Numbers of a
 * connected account (followers, engagement rate, connections) follow `useCreatorStats` in
 * `platforms.ts` instead.
 */
export const hasPostStats = isDemoMode;

/** The data layer every page reads and writes through. */
export function getDataSource(): DataSource {
  // Written as a comparison with the build-time constant and a `require`, not an import at the
  // top of the file, so a build without the flag drops this branch and with it the demo source
  // and its seed data. The function stays synchronous either way.
  if (process.env.NEXT_PUBLIC_WASLA_DEMO === "true") {
    // eslint-disable-next-line @typescript-eslint/no-require-imports
    const demo = require("./demo/demoSource") as typeof import("./demo/demoSource");
    return demo.getDemoSource();
  }
  return apiSource;
}

/** Puts the demo back to its starting state and signs out. Does nothing outside demo mode. */
export function resetDemo(): void {
  if (process.env.NEXT_PUBLIC_WASLA_DEMO === "true") {
    // eslint-disable-next-line @typescript-eslint/no-require-imports
    const store = require("./demo/store") as typeof import("./demo/store");
    store.resetDemo();
  }
}

export { DataError, isDataError } from "./source";
export type { DataSource, SignUpInput } from "./source";
export { DEMO_NOW, DEMO_TODAY } from "./demo/clock";
export { textOf } from "./text";
export type * from "./types";
