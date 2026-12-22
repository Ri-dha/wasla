package iq.wasla.campaigns;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.UUID;

import com.jayway.jsonpath.JsonPath;

import iq.wasla.common.audit.AuditLog;
import iq.wasla.common.audit.AuditLogRepository;
import iq.wasla.common.rls.RlsContext;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

/** PRD C6, FR-02, FR-03, FR-14, NFR-05: a brand invites a creator and the creator accepts or declines (THE-17 AP-12). */
class InvitationIT extends CampaignsIntegrationTest {

    @Autowired
    AuditLogRepository auditRows;

    @Test
    @DisplayName("FR-02, FR-14: inviting sits behind the publishing gate: a verified email and an approved account")
    void theGate() throws Exception {
        Account brand = signUp("BRAND", "Zain Cafe");
        String creator = creatorProfileId(approved("CREATOR", "Ali Eats"));
        String campaign = campaign(brand, new Spec());

        refused(invite(brand, campaign, creator), 403, "email_unverified");
        asSystem("update users set email_verified_at = now() where id = ?::uuid", brand.id());
        refused(invite(brand, campaign, creator), 403, "review_pending");
        asSystem("update users set review_status = 'REJECTED' where id = ?::uuid", brand.id());
        refused(invite(brand, campaign, creator), 403, "review_rejected");
        assertThat(rows(campaign)).isZero();

        asSystem("update users set review_status = 'APPROVED' where id = ?::uuid", brand.id());
        invite(brand, campaign, creator)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").isNotEmpty())
                .andExpect(jsonPath("$.campaignId").value(campaign))
                .andExpect(jsonPath("$.creatorId").value(creator))
                .andExpect(jsonPath("$.state").value("invited"))
                .andExpect(jsonPath("$.origin").value("invitation"))
                .andExpect(jsonPath("$.pitch").value(""))
                .andExpect(jsonPath("$.proposedPrice").value(nullValue()))
                .andExpect(jsonPath("$.decidedAt").value(nullValue()))
                .andExpect(jsonPath("$.dealId").value(nullValue()));
    }

    @Test
    @DisplayName("FR-14, FR-03: a brand invites only to its own open campaign, and only a creator it can see")
    void ownOpenCampaignAndVisibleCreator() throws Exception {
        Account brand = approved("BRAND", "Zain Cafe");
        Account other = approved("BRAND", "Noor Mall");
        Account creator = approved("CREATOR", "Ali Eats");
        Account suspended = approved("CREATOR", "Sara Styles");
        String creatorId = creatorProfileId(creator);
        String open = campaign(brand, new Spec());
        Spec draftSpec = new Spec();
        draftSpec.state = "DRAFT";
        String draft = campaign(brand, draftSpec);
        Spec closedSpec = new Spec();
        closedSpec.state = "CLOSED";
        String closed = campaign(brand, closedSpec);
        asSystem("update users set status = 'SUSPENDED' where id = ?::uuid", suspended.id());

        refused(invite(brand, draft, creatorId), 409, "invalid_state");
        refused(invite(brand, closed, creatorId), 409, "invalid_state");
        refused(invite(other, open, creatorId), 404, "campaign_not_found");
        refused(invite(brand, UUID.randomUUID().toString(), creatorId), 404, "campaign_not_found");
        refused(invite(brand, open, creatorProfileId(suspended)), 404, "profile_not_found");
        refused(invite(brand, open, creatorProfileId(signUp("CREATOR", "Omar Cooks"))), 404, "profile_not_found");
        refused(invite(brand, open, UUID.randomUUID().toString()), 404, "profile_not_found");
        refusedField(invite(brand, open, "not-an-id"), "creatorId");
        refusedField(mvc.perform(post("/api/v1/me/campaigns/" + open + "/invitations")
                .header(HttpHeaders.AUTHORIZATION, brand.auth())), "creatorId");
        invite(creator, open, creatorId).andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/me/campaigns/" + open + "/invitations").header(HttpHeaders.AUTHORIZATION, adminAuth())
                .contentType(MediaType.APPLICATION_JSON).content("{\"creatorId\":\"" + creatorId + "\"}"))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/me/campaigns/" + open + "/invitations")).andExpect(status().isUnauthorized());
        assertThat(rows(open) + rows(draft) + rows(closed)).isZero();
    }

    @Test
    @DisplayName("FR-14, FR-11: one row per campaign and creator: a creator who is invited, has applied or has withdrawn cannot be invited, and an invited creator cannot also apply")
    void oneRowPerCampaignAndCreator() throws Exception {
        Account brand = approved("BRAND", "Zain Cafe");
        Account invitee = approved("CREATOR", "Ali Eats");
        Account applicant = approved("CREATOR", "Sara Styles");
        Account withdrawn = approved("CREATOR", "Omar Cooks");
        String campaign = campaign(brand, new Spec());
        String second = campaign(brand, new Spec());
        applied(applicant, campaign);
        withdraw(withdrawn, applied(withdrawn, campaign)).andExpect(status().isOk());

        invited(brand, campaign, invitee);
        refused(invite(brand, campaign, creatorProfileId(invitee)), 409, "already_applied");
        refused(invite(brand, campaign, creatorProfileId(applicant)), 409, "already_applied");
        refused(invite(brand, campaign, creatorProfileId(withdrawn)), 409, "already_applied");
        refused(apply(invitee, campaign, "{\"pitch\":\"Me too\",\"proposedPrice\":250000}"), 409, "already_applied");
        detail(invitee, campaign).andExpect(jsonPath("$.applyAs.blockedBy").value("already_applied"));
        assertThat(rows(campaign)).isEqualTo(3);

        invited(brand, second, invitee);
        invited(brand, second, applicant);
    }

    @Test
    @DisplayName("FR-14: the creator accepts with their price; the brand sees them under Invited, then accepted among the applicants; no deal is made and every move is audited")
    void acceptWithAPrice() throws Exception {
        Account brand = approved("BRAND", "Zain Cafe");
        Account creator = approved("CREATOR", "Ali Eats");
        String campaign = campaign(brand, new Spec());
        String id = invited(brand, campaign, creator);

        applicants(brand, campaign, "tab", "invited")
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].application.id").value(id))
                .andExpect(jsonPath("$.items[0].application.state").value("invited"))
                .andExpect(jsonPath("$.items[0].creator.displayName").value("Ali Eats"))
                .andExpect(jsonPath("$.counts.invited").value(1))
                .andExpect(jsonPath("$.counts.applicants").value(0))
                .andExpect(jsonPath("$.counts.newApplicants").value(0));
        applicants(brand, campaign).andExpect(jsonPath("$.items", empty()));
        detail(brand, campaign).andExpect(jsonPath("$.counts.invited").value(1));
        mine(creator)
                .andExpect(jsonPath("$.invitations", hasSize(1)))
                .andExpect(jsonPath("$.invitations[0].application.id").value(id))
                .andExpect(jsonPath("$.invitations[0].application.state").value("invited"))
                .andExpect(jsonPath("$.invitations[0].campaign.id").value(campaign))
                .andExpect(jsonPath("$.invitations[0].campaign.budgetMin").value(200_000))
                .andExpect(jsonPath("$.invitations[0].brand.name").value("Zain Cafe"))
                .andExpect(jsonPath("$.rows", empty()))
                .andExpect(jsonPath("$.counts.all").value(0));

        for (String bad : new String[] {"0", "-1", "1.5", "2000000000"}) {
            refusedField(answer(creator, id, "accept-invitation", "{\"proposedPrice\":" + bad + "}"), "proposedPrice");
        }
        answer(creator, id, "accept-invitation", "{\"proposedPrice\":350000}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(id))
                .andExpect(jsonPath("$.state").value("accepted"))
                .andExpect(jsonPath("$.origin").value("invitation"))
                .andExpect(jsonPath("$.proposedPrice").value(350_000))
                .andExpect(jsonPath("$.decidedAt").isNotEmpty())
                .andExpect(jsonPath("$.dealId").value(nullValue()));

        refused(answer(creator, id, "accept-invitation", "{}"), 409, "invalid_state");
        refused(answer(creator, id, "decline-invitation", null), 409, "invalid_state");
        applicants(brand, campaign, "tab", "invited").andExpect(jsonPath("$.items", empty()))
                .andExpect(jsonPath("$.counts.invited").value(0))
                .andExpect(jsonPath("$.counts.applicants").value(1));
        applicants(brand, campaign)
                .andExpect(jsonPath("$.items[0].application.id").value(id))
                .andExpect(jsonPath("$.items[0].application.state").value("accepted"))
                .andExpect(jsonPath("$.items[0].application.proposedPrice").value(350_000));
        mine(creator)
                .andExpect(jsonPath("$.invitations", empty()))
                .andExpect(jsonPath("$.rows[0].application.state").value("accepted"))
                .andExpect(jsonPath("$.rows[0].application.dealId").value(nullValue()))
                .andExpect(jsonPath("$.rows[0].dealState").value(nullValue()))
                .andExpect(jsonPath("$.counts.accepted").value(1));
        assertThat(audit(id)).extracting(AuditLog::getAction, AuditLog::getFromState, AuditLog::getToState, AuditLog::getActorId)
                .containsExactly(tuple("invited", null, "INVITED", UUID.fromString(brand.id())),
                        tuple("invitation_accepted", "INVITED", "ACCEPTED", UUID.fromString(creator.id())));
    }

    @Test
    @DisplayName("FR-14, FR-02: accepting with no price takes the campaign's lower budget; the creator's email must be verified")
    void acceptWithoutAPrice() throws Exception {
        Account brand = approved("BRAND", "Zain Cafe");
        Account creator = approved("CREATOR", "Ali Eats");
        Account second = approved("CREATOR", "Sara Styles");
        String campaign = campaign(brand, new Spec());
        String id = invited(brand, campaign, creator);
        String secondId = invited(brand, campaign, second);

        asSystem("update users set email_verified_at = null where id = ?::uuid", creator.id());
        refused(answer(creator, id, "accept-invitation", null), 403, "email_unverified");
        asSystem("update users set email_verified_at = now() where id = ?::uuid", creator.id());

        answer(creator, id, "accept-invitation", null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.state").value("accepted"))
                .andExpect(jsonPath("$.proposedPrice").value(200_000));
        answer(second, secondId, "accept-invitation", "{}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.proposedPrice").value(200_000));
    }

    @Test
    @DisplayName("FR-14: after a decline the brand cannot invite again, and the creator may still apply while the campaign is open: the declined row becomes the application")
    void declineThenApply() throws Exception {
        Account brand = approved("BRAND", "Zain Cafe");
        Account creator = approved("CREATOR", "Ali Eats");
        String campaign = campaign(brand, new Spec());
        String id = invited(brand, campaign, creator);

        answer(creator, id, "decline-invitation", null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.state").value("declined"))
                .andExpect(jsonPath("$.proposedPrice").value(nullValue()))
                .andExpect(jsonPath("$.decidedAt").isNotEmpty());

        refused(answer(creator, id, "decline-invitation", null), 409, "invalid_state");
        refused(answer(creator, id, "accept-invitation", null), 409, "invalid_state");
        refused(invite(brand, campaign, creatorProfileId(creator)), 409, "already_applied");
        applicants(brand, campaign, "tab", "invited").andExpect(jsonPath("$.items", empty()))
                .andExpect(jsonPath("$.counts.invited").value(0));
        mine(creator).andExpect(jsonPath("$.invitations", empty())).andExpect(jsonPath("$.rows", empty()));
        detail(creator, campaign)
                .andExpect(jsonPath("$.myApplication.state").value("declined"))
                .andExpect(jsonPath("$.applyAs.blockedBy").value(nullValue()));

        apply(creator, campaign, "{\"pitch\":\"I changed my mind.\",\"proposedPrice\":300000}")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(id))
                .andExpect(jsonPath("$.state").value("applied"))
                .andExpect(jsonPath("$.origin").value("invitation"))
                .andExpect(jsonPath("$.proposedPrice").value(300_000))
                .andExpect(jsonPath("$.decidedAt").value(nullValue()))
                .andExpect(jsonPath("$.seenByBrand").value(false));
        assertThat(rows(campaign)).isOne();
        applicants(brand, campaign)
                .andExpect(jsonPath("$.items[0].application.id").value(id))
                .andExpect(jsonPath("$.counts.newApplicants").value(1));
        decide(brand, id, "accept").andExpect(status().isOk());
        assertThat(audit(id)).extracting(AuditLog::getAction, AuditLog::getFromState, AuditLog::getToState, AuditLog::getActorId)
                .containsExactly(tuple("invited", null, "INVITED", UUID.fromString(brand.id())),
                        tuple("invitation_declined", "INVITED", "DECLINED", UUID.fromString(creator.id())),
                        tuple("applied", "DECLINED", "APPLIED", UUID.fromString(creator.id())),
                        tuple("accepted", "APPLIED", "ACCEPTED", UUID.fromString(brand.id())));
    }

    @Test
    @DisplayName("FR-14: an invitation cannot be accepted once the campaign closed; it can still be declined, and then not applied over")
    void afterTheCampaignClosed() throws Exception {
        Account brand = approved("BRAND", "Zain Cafe");
        Account creator = approved("CREATOR", "Ali Eats");
        String campaign = campaign(brand, new Spec());
        String id = invited(brand, campaign, creator);
        asSystem("update campaigns set state = 'CLOSED', closed_at = now() where id = ?::uuid", campaign);

        refused(answer(creator, id, "accept-invitation", "{\"proposedPrice\":250000}"), 409, "invalid_state");
        assertThat(state(id)).isEqualTo("INVITED");
        mine(creator).andExpect(jsonPath("$.invitations[0].campaign.state").value("closed"));

        answer(creator, id, "decline-invitation", null).andExpect(status().isOk());
        refused(apply(creator, campaign, "{\"pitch\":\"Late\",\"proposedPrice\":250000}"), 409, "invalid_state");
        assertThat(state(id)).isEqualTo("DECLINED");
    }

    @Test
    @DisplayName("FR-03, FR-14: only the invited creator answers an invitation; the brand, another creator and an admin cannot")
    void onlyTheInvitedCreatorAnswers() throws Exception {
        Account brand = approved("BRAND", "Zain Cafe");
        Account creator = approved("CREATOR", "Ali Eats");
        Account other = approved("CREATOR", "Sara Styles");
        String campaign = campaign(brand, new Spec());
        String id = invited(brand, campaign, creator);

        for (String move : new String[] {"accept-invitation", "decline-invitation"}) {
            refused(answer(other, id, move, null), 404, "application_not_found");
            refused(answer(creator, UUID.randomUUID().toString(), move, null), 404, "application_not_found");
            refused(answer(creator, "not-an-id", move, null), 404, "application_not_found");
            answer(brand, id, move, null).andExpect(status().isForbidden());
            mvc.perform(post("/api/v1/me/applications/" + id + "/" + move).header(HttpHeaders.AUTHORIZATION, adminAuth()))
                    .andExpect(status().isForbidden());
            mvc.perform(post("/api/v1/me/applications/" + id + "/" + move)).andExpect(status().isUnauthorized());
        }
        for (String move : new String[] {"shortlist", "accept", "reject"}) {
            refused(decide(brand, id, move), 409, "invalid_state");
        }
        refused(withdraw(creator, id), 409, "invalid_state");
        assertThat(state(id)).isEqualTo("INVITED");
        mine(other).andExpect(jsonPath("$.invitations", empty()));
    }

    @Test
    @DisplayName("NFR-05, FR-14: a brand sends a set number of invitations a day (20; 5 in tests); the next answers 429 invitation_limit, and refused attempts do not count")
    void dailyLimit() throws Exception {
        Account brand = approved("BRAND", "Zain Cafe");
        Account otherBrand = approved("BRAND", "Noor Mall");
        Account creator = approved("CREATOR", "Ali Eats");
        String creatorId = creatorProfileId(creator);
        String first = campaign(brand, new Spec());

        invited(brand, first, creator);
        for (int i = 0; i < 6; i++) {
            refused(invite(brand, first, creatorId), 409, "already_applied");
        }
        for (int i = 0; i < 4; i++) {
            invited(brand, campaign(brand, new Spec()), creator);
        }
        String sixth = campaign(brand, new Spec());
        invite(brand, sixth, creatorId)
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("invitation_limit"))
                .andExpect(jsonPath("$.detail").isNotEmpty());
        assertThat(rows(sixth)).isZero();

        invited(otherBrand, campaign(otherBrand, new Spec()), creator);
    }

    @Test
    @DisplayName("FR-14, PRD C6: the creator sees the invited state on the campaign list and page; the brand sees on the creator's card and page which open campaigns are taken")
    void invitedStateOnBothSides() throws Exception {
        Account brand = approved("BRAND", "Zain Cafe");
        Account otherBrand = approved("BRAND", "Noor Mall");
        Account creator = approved("CREATOR", "Ali Eats");
        String creatorId = creatorProfileId(creator);
        Spec spec = new Spec();
        spec.title = "Invited campaign " + UUID.randomUUID();
        String invitedTo = campaign(brand, spec);
        String declinedOn = campaign(brand, new Spec());
        String untouched = campaign(brand, new Spec());
        String id = invited(brand, invitedTo, creator);
        answer(creator, invited(brand, declinedOn, creator), "decline-invitation", null).andExpect(status().isOk());

        mvc.perform(get("/api/v1/campaigns").param("text", spec.title).header(HttpHeaders.AUTHORIZATION, creator.auth()))
                .andExpect(jsonPath("$.items[0].myApplication.id").value(id))
                .andExpect(jsonPath("$.items[0].myApplication.state").value("invited"));
        detail(creator, invitedTo)
                .andExpect(jsonPath("$.myApplication.id").value(id))
                .andExpect(jsonPath("$.myApplication.state").value("invited"))
                .andExpect(jsonPath("$.myApplication.origin").value("invitation"));

        mvc.perform(get("/api/v1/creators/" + creatorId).header(HttpHeaders.AUTHORIZATION, brand.auth()))
                .andExpect(jsonPath("$.viewer.invitedCampaignIds", contains(invitedTo)))
                .andExpect(jsonPath("$.viewer.unavailableCampaignIds", contains(invitedTo, declinedOn)));
        mvc.perform(get("/api/v1/creators").param("text", "Ali Eats").header(HttpHeaders.AUTHORIZATION, brand.auth()))
                .andExpect(jsonPath("$.items[?(@.id == '" + creatorId + "')].invitedCampaignIds[*]", contains(invitedTo)));
        mvc.perform(get("/api/v1/creators/" + creatorId).header(HttpHeaders.AUTHORIZATION, otherBrand.auth()))
                .andExpect(jsonPath("$.viewer.invitedCampaignIds", empty()))
                .andExpect(jsonPath("$.viewer.unavailableCampaignIds", empty()));

        asSystem("update campaigns set state = 'CLOSED', closed_at = now() where id = ?::uuid", invitedTo);
        mvc.perform(get("/api/v1/creators/" + creatorId).header(HttpHeaders.AUTHORIZATION, brand.auth()))
                .andExpect(jsonPath("$.viewer.invitedCampaignIds", empty()))
                .andExpect(jsonPath("$.viewer.unavailableCampaignIds", contains(declinedOn)));
        assertThat(rows(untouched)).isZero();
    }

    private ResultActions invite(Account account, String campaignId, String creatorProfileId) throws Exception {
        return mvc.perform(post("/api/v1/me/campaigns/" + campaignId + "/invitations")
                .header(HttpHeaders.AUTHORIZATION, account.auth()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"creatorId\":\"" + creatorProfileId + "\"}"));
    }

    private String invited(Account brand, String campaignId, Account creator) throws Exception {
        return JsonPath.read(invite(brand, campaignId, creatorProfileId(creator)).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString(), "$.id");
    }

    /** {@code move} is accept-invitation or decline-invitation. */
    private ResultActions answer(Account account, String applicationId, String move, String body) throws Exception {
        var request = post("/api/v1/me/applications/" + applicationId + "/" + move)
                .header(HttpHeaders.AUTHORIZATION, account.auth());
        return mvc.perform(body == null ? request : request.contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private ResultActions mine(Account creator) throws Exception {
        return mvc.perform(get("/api/v1/me/applications").header(HttpHeaders.AUTHORIZATION, creator.auth()));
    }

    private static void refused(ResultActions result, int status, String code) throws Exception {
        result.andExpect(status().is(status)).andExpect(jsonPath("$.code").value(code));
    }

    private static void refusedField(ResultActions result, String field) throws Exception {
        refused(result, 400, "validation_failed");
        result.andExpect(jsonPath("$.fields." + field).isNotEmpty());
    }

    private String state(String applicationId) {
        return RlsContext.asSystem(tx, () -> jdbc.queryForObject(
                "select state from applications where id = ?::uuid", String.class, applicationId));
    }

    private Integer rows(String campaignId) {
        return RlsContext.asSystem(tx, () -> jdbc.queryForObject(
                "select count(*) from applications where campaign_id = ?::uuid", Integer.class, campaignId));
    }

    private List<AuditLog> audit(String applicationId) {
        return RlsContext.asSystem(tx,
                () -> auditRows.findByEntityTypeAndEntityIdOrderByCreatedAtAsc("application", UUID.fromString(applicationId)));
    }
}
