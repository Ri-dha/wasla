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
export const api = createClient<paths>({
  baseUrl: "",
  credentials: "same-origin",
  // Looked up on every call, so tests can replace the global.
  fetch: (request) => globalThis.fetch(request),
});

export function bearer(token: string | null): Record<string, string> {
  return token ? { Authorization: `Bearer ${token}` } : {};
}

let accessTokenSource: (() => string | null) | null = null;

/** AuthProvider registers where the current access token is read from; null when signed out. */
export function setAccessTokenSource(source: (() => string | null) | null): void {
  accessTokenSource = source;
}

/** The Authorization header for the signed-in user; empty when signed out. */
export function authHeaders(): Record<string, string> {
  return bearer(accessTokenSource?.() ?? null);
}

/**
 * A multipart body for the typed client. The generated types describe file parts as strings, so
 * the form is passed as it is; the browser sets the Content-Type with its boundary.
 */
export function formBody(parts: Record<string, Blob | { blob: Blob; name: string } | string>): never {
  const form = new FormData();
  for (const [key, part] of Object.entries(parts)) {
    if (typeof part === "string") form.append(key, part);
    else if (part instanceof Blob) form.append(key, part);
    else form.append(key, part.blob, part.name);
  }
  return form as never;
}

/** A JSON part of a multipart body: Spring reads it only with this content type. */
export function jsonPart(value: unknown): Blob {
  return new Blob([JSON.stringify(value)], { type: "application/json" });
}

/** The error of a failed call as a problem; anything that is not the API's JSON becomes an empty one. */
export function asProblem(error: unknown): ApiProblem {
  return error && typeof error === "object" ? (error as ApiProblem) : {};
}
