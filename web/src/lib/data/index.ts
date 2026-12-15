import { apiSource } from "./apiSource";
import { getDemoSource } from "./demo/demoSource";
import type { DataSource } from "./source";

/** True when the site runs on the in-memory demo data instead of the API. */
export const isDemoMode = process.env.NEXT_PUBLIC_WASLA_DEMO === "true";

/** The data layer every page reads and writes through. */
export function getDataSource(): DataSource {
  return isDemoMode ? getDemoSource() : apiSource;
}

export { DataError, isDataError } from "./source";
export type { DataSource, SignUpInput } from "./source";
export { DEMO_NOW, DEMO_TODAY } from "./demo/clock";
export { resetDemo } from "./demo/store";
export { textOf } from "./text";
export type * from "./types";
