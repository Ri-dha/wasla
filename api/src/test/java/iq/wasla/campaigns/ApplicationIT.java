package iq.wasla.campaigns;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import iq.wasla.common.audit.AuditLog;
import iq.wasla.common.audit.AuditLogRepository;
import iq.wasla.common.rls.RlsContext;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.ResultActions;

/** PRD C4, FR-02, FR-03, FR-11, FR-12, NFR-05: a creator applies, withdraws and lists their applications (AP-04, AP-05). */
class ApplicationIT extends CampaignsIntegrationTest {

    private static final String MINE = "/api/v1/me/applications";
    private static final String GOOD = "{\"pitch\":\"  I film food every week.  \",\"proposedPrice\":250000}";

    @Autowired
    AuditLogRepository auditRows;

    @Test
    @DisplayName("FR-11, PRD C4: a creator applies with a pitch and a price; the row and an audit row are written")
    void applies() throws Exception {
        Account brand = approved("BRAND", "Zain Cafe");
        Account creator = approved("CREATOR", "Ali Eats");
        String campaign = campaign(brand, new Spec());

        String id = com.jayway.jsonpath.JsonPath.read(apply(creator, campaign, GOOD)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").isNotEmpty())
                .andExpect(jsonPath("$.campaignId").value(campaign))
                .andExpect(jsonPath("$.creatorId").value(creatorProfileId(creator)))
                .andExpect(jsonPath("$.state").value("applied"))
                .andExpect(jsonPath("$.origin").value("application"))
                .andExpect(jsonPath("$.pitch").value("I film food every week."))
                .andExpect(jsonPath("$.proposedPrice").value(250000))
                .andExpect(jsonPath("$.createdAt").isNotEmpty())
                .andExpect(jsonPath("$.decidedAt").value(nullValue()))
                .andExpect(jsonPath("$.seenByBrand").value(false))
                .andExpect(jsonPath("$.dealId").value(nullValue()))
                .andReturn().getResponse().getContentAsString(), "$.id");

        assertThat(audit(id)).extracting(AuditLog::getAction, AuditLog::getFromState, AuditLog::getToState, AuditLog::getActorId)
                .containsExactly(tuple("applied", null, "APPLIED", UUID.fromString(creator.id())));
    }

    @Test
    @DisplayName("FR-02: applying needs a verified email and an approved account; each gate answers its own code")
    void theGate() throws Exception {
        Account brand = approved("BRAND", "Zain Cafe");
        Account creator = signUp("CREATOR", "Ali Eats");
        String campaign = campaign(brand, new Spec());

        refused(apply(creator, campaign, GOOD), 403, "email_unverified");
        asSystem("update users set email_verified_at = now() where id = ?::uuid", creator.id());
        refused(apply(creator, campaign, GOOD), 403, "review_pending");
        asSystem("update users set review_status = 'REJECTED' where id = ?::uuid", creator.id());
        refused(apply(creator, campaign, GOOD), 403, "review_rejected");
        asSystem("update users set review_status = 'APPROVED' where id = ?::uuid", creator.id());
        apply(creator, campaign, GOOD).andExpect(status().isCreated());
    }

    @Test
    @DisplayName("PRD C4, FR-11: a campaign's follower minimum does not stop an application, and any whole price is taken, also outside the budget")
    void followerMinimumAndBudgetAreNotEnforced() throws Exception {
        Account brand = approved("BRAND", "Zain Cafe");
        Account creator = approved("CREATOR", "Ali Eats");
        Spec spec = new Spec();
        spec.followerMin = 50_000;
        String campaign = campaign(brand, spec);

        apply(creator, campaign, "{\"pitch\":\"Mine\",\"proposedPrice\":9000000}")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.proposedPrice").value(9000000));
    }

    @Test
    @DisplayName("FR-12, FR-03: not open answers invalid_state when the creator may see the campaign, and not found when they may not")
    void notOpen() throws Exception {
        Account brand = approved("BRAND", "Zain Cafe");
        Account creator = approved("CREATOR", "Ali Eats");
        Account other = approved("CREATOR", "Sara Travels");
        Spec draft = new Spec();
        draft.state = "DRAFT";
        String campaign = campaign(brand, new Spec());
        String application = applied(creator, campaign);
        withdraw(creator, application).andExpect(status().isOk());
        asSystem("update campaigns set state = 'CLOSED', closed_at = now() where id = ?::uuid", campaign);

        refused(apply(creator, campaign, GOOD), 409, "invalid_state");
        refused(apply(other, campaign, GOOD), 404, "campaign_not_found");
        refused(apply(creator, campaign(brand, draft), GOOD), 404, "campaign_not_found");
        refused(apply(creator, UUID.randomUUID().toString(), GOOD), 404, "campaign_not_found");
        refused(apply(creator, "not-an-id", GOOD), 404, "campaign_not_found");

        String ofSuspended = campaign(brand, new Spec());
        withdraw(creator, applied(creator, ofSuspended)).andExpect(status().isOk());
        asSystem("update users set status = 'SUSPENDED' where id = ?::uuid", brand.id());
        refused(apply(creator, ofSuspended, GOOD), 409, "invalid_state");
        refused(apply(other, ofSuspended, GOOD), 404, "campaign_not_found");
    }

    @Test
    @DisplayName("FR-12: applying is allowed at 23:59 Baghdad time on the deadline day and refused after midnight")
    void deadlineDayInBaghdad() throws Exception {
        Account brand = approved("BRAND", "Zain Cafe");
        Account early = approved("CREATOR", "Ali Eats");
        Account late = approved("CREATOR", "Sara Travels");
        Spec spec = new Spec();
        spec.deadline = LocalDate.parse("2027-03-20");
        String campaign = campaign(brand, spec);

        TestClock.setBaghdad("2027-03-20T23:59:00");
        apply(early, campaign, GOOD).andExpect(status().isCreated());

        TestClock.setBaghdad("2027-03-21T00:00:30");
        refused(apply(late, campaign, GOOD), 409, "deadline_passed");
    }

    @Test
    @DisplayName("FR-11, FR-14: a second application is refused in every state but withdrawn and declined")
    void onlyOnce() throws Exception {
        Account brand = approved("BRAND", "Zain Cafe");
        Account creator = approved("CREATOR", "Ali Eats");
        String campaign = campaign(brand, new Spec());
        String id = applied(creator, campaign);

        for (String state : new String[] {"APPLIED", "SHORTLISTED", "ACCEPTED", "REJECTED", "INVITED"}) {
            asSystem("update applications set state = ? where id = ?::uuid", state, id);
            refused(apply(creator, campaign, GOOD), 409, "already_applied");
        }
        assertThat(rows(campaign)).isOne();
    }

    @Test
    @DisplayName("FR-11: withdraw then apply again reuses the row: applied, new pitch and price, unseen, undecided")
    void withdrawThenApplyAgain() throws Exception {
        Account brand = approved("BRAND", "Zain Cafe");
        Account creator = approved("CREATOR", "Ali Eats");
        String campaign = campaign(brand, new Spec());
        String id = applied(creator, campaign);
        asSystem("update applications set seen_by_brand = true, state = 'SHORTLISTED' where id = ?::uuid", id);

        withdraw(creator, id)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(id))
                .andExpect(jsonPath("$.state").value("withdrawn"))
                .andExpect(jsonPath("$.decidedAt").isNotEmpty())
                .andExpect(jsonPath("$.seenByBrand").value(true));
        refused(withdraw(creator, id), 409, "invalid_state");

        apply(creator, campaign, "{\"pitch\":\"A better idea\",\"proposedPrice\":300000}")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(id))
                .andExpect(jsonPath("$.state").value("applied"))
                .andExpect(jsonPath("$.pitch").value("A better idea"))
                .andExpect(jsonPath("$.proposedPrice").value(300000))
                .andExpect(jsonPath("$.decidedAt").value(nullValue()))
                .andExpect(jsonPath("$.seenByBrand").value(false));

        assertThat(rows(campaign)).isOne();
        UUID actor = UUID.fromString(creator.id());
        assertThat(audit(id)).extracting(AuditLog::getAction, AuditLog::getFromState, AuditLog::getToState, AuditLog::getActorId)
                .containsExactly(tuple("applied", null, "APPLIED", actor),
                        tuple("withdrawn", "SHORTLISTED", "WITHDRAWN", actor),
                        tuple("applied", "WITHDRAWN", "APPLIED", actor));
    }

    @Test
    @DisplayName("FR-11: the pitch is 1 to 1,000 characters after trimming and the price a whole number from 1 to 1,000,000,000")
    void validation() throws Exception {
        Account brand = approved("BRAND", "Zain Cafe");
        Account creator = approved("CREATOR", "Ali Eats");
        String campaign = campaign(brand, new Spec());

        for (String pitch : new String[] {"\"\"", "\"   \"", "null", "\"" + "p".repeat(1001) + "\""}) {
            invalid(apply(creator, campaign, "{\"pitch\":" + pitch + ",\"proposedPrice\":250000}"), "pitch");
        }
        for (String price : new String[] {"0", "-5", "1.5", "1000000001", "null"}) {
            invalid(apply(creator, campaign, "{\"pitch\":\"Mine\",\"proposedPrice\":" + price + "}"), "proposedPrice");
        }
        apply(creator, campaign, "{}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields.pitch").isNotEmpty())
                .andExpect(jsonPath("$.fields.proposedPrice").isNotEmpty());
        assertThat(rows(campaign)).isZero();

        apply(creator, campaign, "{\"pitch\":\"" + "p".repeat(1000) + "\",\"proposedPrice\":1000000000}")
                .andExpect(status().isCreated());
    }

    @Test
    @DisplayName("NFR-05: a creator may try to apply 20 times an hour; the next attempt is rate limited")
    void rateLimit() throws Exception {
        Account brand = approved("BRAND", "Zain Cafe");
        Account creator = approved("CREATOR", "Ali Eats");
        Account other = approved("CREATOR", "Sara Travels");
        String campaign = campaign(brand, new Spec());

        for (int i = 0; i < ApplicationService.APPLIES_PER_HOUR; i++) {
            invalid(apply(creator, campaign, "{\"pitch\":\"\",\"proposedPrice\":250000}"), "pitch");
        }
        refused(apply(creator, campaign, GOOD), 429, "rate_limited");
        apply(other, campaign, GOOD).andExpect(status().isCreated());
    }

    @Test
    @DisplayName("FR-03: a creator cannot withdraw someone else's application; applying and withdrawing are for creators")
    void othersAreRefused() throws Exception {
        Account brand = approved("BRAND", "Zain Cafe");
        Account creator = approved("CREATOR", "Ali Eats");
        Account other = approved("CREATOR", "Sara Travels");
        String campaign = campaign(brand, new Spec());
        String id = applied(creator, campaign);

        refused(withdraw(other, id), 404, "application_not_found");
        refused(withdraw(creator, UUID.randomUUID().toString()), 404, "application_not_found");
        refused(withdraw(creator, "not-an-id"), 404, "application_not_found");
        withdraw(brand, id).andExpect(status().isForbidden());
        apply(brand, campaign, GOOD).andExpect(status().isForbidden());
        mvc.perform(get(MINE).header(HttpHeaders.AUTHORIZATION, brand.auth())).andExpect(status().isForbidden());
        mvc.perform(get(MINE).header(HttpHeaders.AUTHORIZATION, adminAuth())).andExpect(status().isForbidden());
        mvc.perform(get(MINE)).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/v1/campaigns/" + campaign + "/applications")).andExpect(status().isUnauthorized());
        assertThat(state(id)).isEqualTo("APPLIED");
    }

    @Test
    @DisplayName("PRD C4: my applications, newest first, with the campaign, the brand and a count per tab; closed campaigns stay listed")
    void listMine() throws Exception {
        Account brand = approved("BRAND", "Zain Cafe");
        Account creator = approved("CREATOR", "Ali Eats");
        Account other = approved("CREATOR", "Sara Travels");
        Map<String, String> ids = new java.util.LinkedHashMap<>();
        int minute = 0;
        for (String state : List.of("APPLIED", "SHORTLISTED", "ACCEPTED", "REJECTED", "WITHDRAWN", "INVITED", "DECLINED")) {
            Spec spec = new Spec();
            spec.title = "Campaign " + state;
            String campaign = campaign(brand, spec);
            String id = applied(creator, campaign);
            asSystem("update applications set state = ?, applied_at = now() - make_interval(mins => ?) where id = ?::uuid",
                    state, 100 - minute++, id);
            ids.put(state, id);
        }
        applied(other, campaign(brand, new Spec()));
        asSystem("update campaigns set state = 'CLOSED', closed_at = now() where title = 'Campaign ACCEPTED'");

        mvc.perform(get(MINE).header(HttpHeaders.AUTHORIZATION, creator.auth()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.rows[*].application.id", contains(ids.get("WITHDRAWN"), ids.get("REJECTED"),
                        ids.get("ACCEPTED"), ids.get("SHORTLISTED"), ids.get("APPLIED"))))
                .andExpect(jsonPath("$.invitations[*].application.id", contains(ids.get("INVITED"))))
                .andExpect(jsonPath("$.counts.all").value(5))
                .andExpect(jsonPath("$.counts.waiting").value(1))
                .andExpect(jsonPath("$.counts.shortlisted").value(1))
                .andExpect(jsonPath("$.counts.accepted").value(1))
                .andExpect(jsonPath("$.counts.rejected").value(1))
                .andExpect(jsonPath("$.counts.withdrawn").value(1))
                .andExpect(jsonPath("$.rows[2].application.state").value("accepted"))
                .andExpect(jsonPath("$.rows[2].application.proposedPrice").value(250000))
                .andExpect(jsonPath("$.rows[2].campaign.title").value("Campaign ACCEPTED"))
                .andExpect(jsonPath("$.rows[2].campaign.state").value("closed"))
                .andExpect(jsonPath("$.rows[2].campaign.platforms", contains("instagram")))
                .andExpect(jsonPath("$.rows[2].campaign.deliverableTypes", contains("reel")))
                .andExpect(jsonPath("$.rows[2].campaign.budgetMin").value(200000))
                .andExpect(jsonPath("$.rows[2].campaign.budgetMax").value(400000))
                .andExpect(jsonPath("$.rows[2].campaign.applicationDeadline").value(TODAY.plusDays(10).toString()))
                .andExpect(jsonPath("$.rows[2].campaign.id").isNotEmpty())
                .andExpect(jsonPath("$.rows[2].brand.id").value(brandProfileId(brand)))
                .andExpect(jsonPath("$.rows[2].brand.name").value("Zain Cafe"))
                .andExpect(jsonPath("$.rows[2].dealState").value(nullValue()));

        mvc.perform(get(MINE).header(HttpHeaders.AUTHORIZATION, approved("CREATOR", "New").auth()))
                .andExpect(jsonPath("$.rows", hasSize(0)))
                .andExpect(jsonPath("$.invitations", hasSize(0)))
                .andExpect(jsonPath("$.counts.all").value(0));
    }

    private static void refused(ResultActions result, int status, String code) throws Exception {
        result.andExpect(status().is(status)).andExpect(jsonPath("$.code").value(code));
    }

    private static void invalid(ResultActions result, String field) throws Exception {
        result.andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("validation_failed"))
                .andExpect(jsonPath("$.fields." + field).isNotEmpty());
    }

    private Integer rows(String campaignId) {
        return RlsContext.asSystem(tx, () -> jdbc.queryForObject(
                "select count(*) from applications where campaign_id = ?::uuid", Integer.class, campaignId));
    }

    private String state(String applicationId) {
        return RlsContext.asSystem(tx, () -> jdbc.queryForObject(
                "select state from applications where id = ?::uuid", String.class, applicationId));
    }

    private List<AuditLog> audit(String applicationId) {
        return RlsContext.asSystem(tx,
                () -> auditRows.findByEntityTypeAndEntityIdOrderByCreatedAtAsc("application", UUID.fromString(applicationId)));
    }
}
