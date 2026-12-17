import { asProblem } from "@/lib/api/client";
import { DataError } from "../source";
import type { DataErrorCode } from "../types";

/** API codes whose data-layer name differs. Every other code is passed through unchanged. */
export const API_CODE_TO_DATA_CODE: Record<string, DataErrorCode> = {
  invalid_credentials: "wrong_credentials",
  invalid_session: "not_signed_in",
  validation_failed: "validation",
};

/** For answers that carry no problem detail (the security filter's 401 and 403, a proxy's error page). */
const STATUS_TO_DATA_CODE: Record<number, DataErrorCode> = {
  401: "not_signed_in",
  403: "not_allowed",
  404: "not_found",
  413: "file_too_large",
  429: "rate_limited",
};

export function toDataError(error: unknown, status: number): DataError {
  const problem = asProblem(error);
  const code = problem.code ? (API_CODE_TO_DATA_CODE[problem.code] ?? (problem.code as DataErrorCode)) : (STATUS_TO_DATA_CODE[status] ?? "generic");
  const field = Object.keys(problem.fields ?? {})[0];
  return new DataError(code, field ? { field } : {});
}

interface Outcome<T> {
  data?: T;
  error?: unknown;
  response: Response;
}

/** The body of a successful call; a refused one throws its `DataError`, an unreachable API `network`. */
export async function unwrap<T>(call: Promise<Outcome<T>>): Promise<NonNullable<T>> {
  let outcome: Outcome<T>;
  try {
    outcome = await call;
  } catch {
    throw new DataError("network");
  }
  if (!outcome.response.ok) throw toDataError(outcome.error, outcome.response.status);
  return outcome.data as NonNullable<T>;
}

/** Same as `unwrap`, with one code answered as `null` instead of thrown. */
export async function unwrapOrNull<T>(call: Promise<Outcome<T>>, nullCode: DataErrorCode): Promise<NonNullable<T> | null> {
  try {
    return await unwrap(call);
  } catch (reason) {
    if (reason instanceof DataError && reason.code === nullCode) return null;
    throw reason;
  }
}
