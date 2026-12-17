import { api, authHeaders, formBody } from "@/lib/api/client";
import type { DataSource } from "../source";
import type { FileRef } from "../types";
import { unwrap } from "./errors";
import { toFileRef } from "./mappers";

export const files: Partial<DataSource["files"]> = {
  async upload(file, name, purpose = "MESSAGE_ATTACHMENT") {
    const body = formBody({ file: name ? { blob: file, name } : file, purpose });
    return toFileRef(await unwrap(api.POST("/api/v1/files", { body, headers: authHeaders() })));
  },
};

/**
 * True for a file the API serves only to its owner or an admin, with the access token. Logos and
 * profile photos live under /api/v1/public/files/ and load as plain URLs.
 */
export function needsToken(file: FileRef): boolean {
  return file.url.startsWith("/api/v1/files/");
}

export async function downloadFile(file: FileRef): Promise<Blob> {
  const bytes = await unwrap(api.GET("/api/v1/files/{id}", { params: { path: { id: file.id } }, headers: authHeaders(), parseAs: "blob" }));
  return bytes as unknown as Blob;
}
