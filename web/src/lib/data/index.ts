import { apiSource } from "./apiSource";
import type { DataSource } from "./source";

/** True when the site runs on the in-memory demo data instead of the API. */
export const isDemoMode = process.env.NEXT_PUBLIC_WASLA_DEMO === "true";

/**
 * Whether creators come with follower and engagement numbers. Only the demo has them until
 * platforms connect (THE-24 to THE-28); without them pages hide the platform, follower and
 * engagement filters and sorts and the "verified first" line.
 */
export const hasCreatorStats = isDemoMode;

/** Whether a party can raise a dispute on a deal. Only the demo can until THE-23; without it pages hide the button. */
export const hasDisputes = isDemoMode;

/**
 * Whether deliverables can be submitted and reviewed and payments marked and confirmed. Only the
 * demo can until THE-19 and THE-20; without it the Work tab shows them with nothing to press.
 */
export const hasDealWork = isDemoMode;

/** Whether a deal has a message thread. Only the demo has one until THE-21. */
export const hasMessages = isDemoMode;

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
