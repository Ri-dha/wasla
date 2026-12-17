import { api, authHeaders } from "@/lib/api/client";
import type { DataSource } from "../source";
import { unwrapOrNull } from "./errors";
import { toUser } from "./mappers";

export const session: Partial<DataSource["session"]> = {
  async currentUser() {
    const user = await unwrapOrNull(api.GET("/api/v1/me", { headers: authHeaders() }), "not_signed_in");
    return user ? toUser(user) : null;
  },
};
