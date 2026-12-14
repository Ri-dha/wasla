import createClient from "openapi-fetch";
import type { components, paths } from "./schema";

export type UserView = components["schemas"]["UserView"];
export type AuthResponse = components["schemas"]["AuthResponse"];

/** Problem detail returned by the API on errors; `code` maps to errors.* in the dictionaries. */
export interface ApiProblem {
  status?: number;
  code?: string;
  detail?: string;
  fields?: Record<string, string>;
}

/**
 * Typed client generated from the API's OpenAPI spec. Requests go to the same origin and Next.js
 * rewrites /api/* to the Spring Boot API, so the refresh cookie stays first-party.
 */
export const api = createClient<paths>({ baseUrl: "", credentials: "same-origin" });

export function bearer(token: string | null): Record<string, string> {
  return token ? { Authorization: `Bearer ${token}` } : {};
}

/** The error of a failed call as a problem; anything that is not the API's JSON becomes an empty one. */
export function asProblem(error: unknown): ApiProblem {
  return error && typeof error === "object" ? (error as ApiProblem) : {};
}
