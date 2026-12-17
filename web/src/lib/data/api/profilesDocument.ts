import { api, authHeaders, formBody } from "@/lib/api/client";
import type { DataSource } from "../source";
import { unwrap, unwrapOrNull } from "./errors";
import { toAccountDocument } from "./mappers";

export const documentMethods: Partial<DataSource["profiles"]> = {
  async myDocument() {
    const document = await unwrapOrNull(api.GET("/api/v1/me/document", { headers: authHeaders() }), "document_not_found");
    return document ? toAccountDocument(document) : null;
  },
  async submitDocument(file, name) {
    const body = formBody({ document: name ? { blob: file, name } : file });
    return toAccountDocument(await unwrap(api.PUT("/api/v1/me/document", { body, headers: authHeaders() })));
  },
};
