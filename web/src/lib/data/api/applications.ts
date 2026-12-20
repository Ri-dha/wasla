import { api, authHeaders } from "@/lib/api/client";
import type { DataSource } from "../source";
import { unwrap } from "./errors";
import { toApplication, toMyApplications } from "./mappersApplications";

/** The creator's side of applications (THE-15). The brand's side and invitations come with THE-16 and THE-17. */
export const applications: Partial<DataSource["applications"]> = {
  async apply(campaignId, input) {
    return toApplication(
      await unwrap(api.POST("/api/v1/campaigns/{id}/applications", { params: { path: { id: campaignId } }, body: { pitch: input.pitch, proposedPrice: input.proposedPrice }, headers: authHeaders() })),
    );
  },
  async withdraw(applicationId) {
    return toApplication(await unwrap(api.POST("/api/v1/me/applications/{id}/withdraw", { params: { path: { id: applicationId } }, headers: authHeaders() })));
  },
  async listMine() {
    return toMyApplications(await unwrap(api.GET("/api/v1/me/applications", { headers: authHeaders() })));
  },
};
