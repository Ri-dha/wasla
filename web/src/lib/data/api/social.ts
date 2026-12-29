import { api, authHeaders } from "@/lib/api/client";
import type { DataSource } from "../source";
import { unwrap } from "./errors";
import { toSocialAccountView } from "./mappersSocial";

/**
 * Platform connections (THE-24). Connecting is the platform's own sign-in: `connect` and
 * `reconnect` answer with the address to send the browser to, the platform sends it back to
 * `routes.socialCallback`, and that page hands the code and state to `completeConnect`.
 */
export const social: DataSource["social"] = {
  async platforms() {
    // No token: the answer is the same for everyone, signed in or not.
    const view = await unwrap(api.GET("/api/v1/platforms"));
    return (view.platforms ?? []).map((option) => ({ platform: option.platform ?? "instagram", simulated: option.simulated ?? false }));
  },
  async list() {
    return (await unwrap(api.GET("/api/v1/me/social-accounts", { headers: authHeaders() }))).map(toSocialAccountView);
  },
  async connect(platform) {
    const view = await unwrap(api.POST("/api/v1/me/social-accounts/{platform}/connect", { params: { path: { platform } }, headers: authHeaders() }));
    return { authorizeUrl: view.authorizeUrl ?? "" };
  },
  async reconnect(accountId) {
    const view = await unwrap(api.POST("/api/v1/me/social-accounts/{id}/reconnect", { params: { path: { id: accountId } }, headers: authHeaders() }));
    return { authorizeUrl: view.authorizeUrl ?? "" };
  },
  async completeConnect(platform, input) {
    return toSocialAccountView(
      await unwrap(api.POST("/api/v1/social/callback/{platform}", { params: { path: { platform } }, body: { code: input.code, state: input.state }, headers: authHeaders() })),
    );
  },
  async disconnect(accountId) {
    await unwrap(api.DELETE("/api/v1/me/social-accounts/{id}", { params: { path: { id: accountId } }, headers: authHeaders() }));
  },
  async sampleAccounts(platform) {
    const view = await unwrap(api.GET("/api/v1/dev/fake-platforms/{platform}/accounts", { params: { path: { platform } }, headers: authHeaders() }));
    return (view.accounts ?? []).map((account) => ({
      key: account.key ?? "",
      handle: account.handle ?? "",
      followers: account.followers ?? 0,
      behaviour: account.behaviour === "token_refused" || account.behaviour === "temporary_failure" ? account.behaviour : "ok",
    }));
  },
};
