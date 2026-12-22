import { api, authHeaders } from "@/lib/api/client";
import type { DataSource } from "../source";
import type { Application } from "../types";
import { unwrap } from "./errors";
import { toApplicantList } from "./mappersApplicants";
import { toApplication, toMyApplications } from "./mappersApplications";

type Move = "shortlist" | "unshortlist" | "accept" | "reject";

async function decide(applicationId: string, move: Move): Promise<Application> {
  return toApplication(await unwrap(api.POST(`/api/v1/me/applications/{id}/${move}`, { params: { path: { id: applicationId } }, headers: authHeaders() })));
}

/** The creator's side of applications (THE-15), the brand's (THE-16) and invitations (THE-17). */
export const applications: DataSource["applications"] = {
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
  async listForCampaign(campaignId, query = {}) {
    return toApplicantList(
      await unwrap(
        api.GET("/api/v1/me/campaigns/{id}/applications", {
          params: {
            path: { id: campaignId },
            query: {
              tab: query.tab,
              text: query.text?.trim() || undefined,
              // Follower and engagement numbers are not built yet (THE-24): those sorts and the platform filter fall back to newest, unfiltered.
              sort: query.sort === "price" ? "price" : "newest",
              page: query.page,
              pageSize: query.pageSize,
            },
          },
          headers: authHeaders(),
        }),
      ),
    );
  },
  shortlist: (applicationId) => decide(applicationId, "shortlist"),
  removeFromShortlist: (applicationId) => decide(applicationId, "unshortlist"),
  async accept(applicationId) {
    const application = await decide(applicationId, "accept");
    // Deals are not built yet (THE-18): accepting records the decision and there is no deal to open.
    return { application, dealId: application.dealId };
  },
  reject: (applicationId) => decide(applicationId, "reject"),
  async invite(campaignId, creatorId) {
    return toApplication(await unwrap(api.POST("/api/v1/me/campaigns/{id}/invitations", { params: { path: { id: campaignId } }, body: { creatorId }, headers: authHeaders() })));
  },
  async acceptInvitation(applicationId, input = {}) {
    const application = toApplication(
      await unwrap(api.POST("/api/v1/me/applications/{id}/accept-invitation", { params: { path: { id: applicationId } }, body: { proposedPrice: input.proposedPrice }, headers: authHeaders() })),
    );
    // Deals are not built yet (THE-18): accepting records the answer and there is no deal to open.
    return { application, dealId: application.dealId };
  },
  async declineInvitation(applicationId) {
    return toApplication(await unwrap(api.POST("/api/v1/me/applications/{id}/decline-invitation", { params: { path: { id: applicationId } }, headers: authHeaders() })));
  },
};
