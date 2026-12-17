import { describe, expect, it } from "vitest";
import { DataError } from "../source";
import { API_CODE_TO_DATA_CODE, toDataError, unwrap, unwrapOrNull } from "./errors";

const answer = (status: number, body?: unknown) => ({ data: undefined, error: body, response: new Response(null, { status }) });

describe("problem detail to DataError", () => {
  it("renames the codes in the table and passes every other code through", () => {
    expect(API_CODE_TO_DATA_CODE).toEqual({ invalid_credentials: "wrong_credentials", invalid_session: "not_signed_in", validation_failed: "validation" });
    expect(toDataError({ code: "invalid_credentials" }, 401).code).toBe("wrong_credentials");
    expect(toDataError({ code: "invalid_session" }, 401).code).toBe("not_signed_in");
    expect(toDataError({ code: "file_type_not_allowed" }, 415).code).toBe("file_type_not_allowed");
    expect(toDataError({ code: "note_too_long" }, 400).code).toBe("note_too_long");
  });

  it("names the first refused field of a validation problem", () => {
    const error = toDataError({ code: "validation_failed", fields: { email: "must be an email" } }, 400);
    expect(error).toBeInstanceOf(DataError);
    expect(error.code).toBe("validation");
    expect(error.details).toEqual({ field: "email" });
  });

  it("lists every refused field when there are several, and names the field of any other code", () => {
    expect(toDataError({ code: "validation_failed", fields: { brief: "x", platforms: "y" } }, 400).details).toEqual({ field: "brief", fields: "brief,platforms" });
    expect(toDataError({ code: "invalid_state", fields: { budgetMin: "locked" } }, 409)).toMatchObject({ code: "invalid_state", details: { field: "budgetMin" } });
  });

  it("falls back to the status when the answer has no problem detail", () => {
    expect(toDataError(undefined, 401).code).toBe("not_signed_in");
    expect(toDataError("", 403).code).toBe("not_allowed");
    expect(toDataError(undefined, 404).code).toBe("not_found");
    expect(toDataError("<html>", 413).code).toBe("file_too_large");
    expect(toDataError(undefined, 429).code).toBe("rate_limited");
    expect(toDataError("<html>", 502).code).toBe("generic");
  });
});

describe("unwrap", () => {
  it("returns the body of a successful call", async () => {
    expect(await unwrap(Promise.resolve({ data: { id: "1" }, response: new Response(null, { status: 200 }) }))).toEqual({ id: "1" });
  });

  it("throws the DataError of a refused call", async () => {
    await expect(unwrap(Promise.resolve(answer(409, { code: "invalid_state" })))).rejects.toMatchObject({ name: "DataError", code: "invalid_state" });
  });

  it("reports an unreachable API as network", async () => {
    await expect(unwrap(Promise.reject(new TypeError("fetch failed")))).rejects.toMatchObject({ code: "network" });
  });

  it("unwrapOrNull answers null for the given code only", async () => {
    expect(await unwrapOrNull(Promise.resolve(answer(404, { code: "document_not_found" })), "document_not_found")).toBeNull();
    await expect(unwrapOrNull(Promise.resolve(answer(404, { code: "user_not_found" })), "document_not_found")).rejects.toMatchObject({ code: "user_not_found" });
  });
});
