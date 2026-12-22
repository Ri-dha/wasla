package iq.wasla.deals;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.jayway.jsonpath.JsonPath;

import iq.wasla.common.audit.AuditLog;
import iq.wasla.common.rls.RlsContext;
import iq.wasla.payments.PaymentTrigger;
import iq.wasla.profiles.DeliverableFormat;
import iq.wasla.profiles.Platform;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;

/** PRD D1, FR-17: accepting an application or an invitation opens a negotiating deal with version 1 of the terms (THE-18 D-03). */
class DealCreationIT extends DealsIntegrationTest {

    @Autowired
    DealBackfill backfill;

    @Autowired
    ContractTermsRepository termsRows;

    @Test
    @DisplayName("FR-17: a brand accepts an application and gets the id of a negotiating deal whose first terms come from the campaign and the creator's price")
    void acceptingAnApplicationOpensADeal() throws Exception {
        Account brand = approved("BRAND", "Zain Cafe");
        Account creator = approved("CREATOR", "Ali Eats");
        Spec spec = new Spec();
        spec.platforms = List.of("TIKTOK", "INSTAGRAM");
        spec.types = List.of("VIDEO", "STORY", "REEL");
        String campaign = campaign(brand, spec);
        String application = applied(creator, campaign, 250_001);
        LocalDate contentDate = spec.deadline.plusDays(10);

        String dealId = JsonPath.read(decide(brand, application, "accept").andExpect(status().isOk())
                .andExpect(jsonPath("$.state").value("accepted"))
                .andReturn().getResponse().getContentAsString(), "$.dealId");

        Map<String, Object> deal = RlsContext.asSystem(tx, () -> jdbc.queryForMap("select * from deals where id = ?::uuid", dealId));
        assertThat(deal).containsEntry("state", "NEGOTIATING").containsEntry("current_version", 1)
                .containsEntry("locked_version", null).containsEntry("started_at", null);
        assertThat(deal.get("campaign_id")).hasToString(campaign);
        assertThat(deal.get("application_id")).hasToString(application);
        assertThat(deal.get("brand_profile_id")).hasToString(brandProfileId(brand));
        assertThat(deal.get("creator_profile_id")).hasToString(creatorProfileId(creator));

        ContractTerms first = RlsContext.asSystem(tx, () -> termsRows.findByDealIdOrderByVersionDesc(UUID.fromString(dealId))).get(0);
        assertThat(first.getVersion()).isEqualTo(1);
        assertThat(first.getEditedBy()).isEqualTo(TermsEditor.SYSTEM);
        assertThat(first.getEditedByUserId()).isNull();
        assertThat(first.getAcceptedByBrandAt()).isNull();
        assertThat(first.getAcceptedByCreatorAt()).isNull();
        assertThat(first.getLockedAt()).isNull();
        assertThat(first.content()).isEqualTo(new TermsContent(
                List.of(new TermsDeliverable("1 reel", DeliverableFormat.REEL, Platform.INSTAGRAM, contentDate),
                        new TermsDeliverable("1 story", DeliverableFormat.STORY, Platform.INSTAGRAM, contentDate),
                        new TermsDeliverable("1 video", DeliverableFormat.VIDEO, Platform.TIKTOK, contentDate)),
                250_001, 1, UsageRights.ORGANIC_REPOST_3M,
                List.of(new TermsPayment(PaymentTrigger.ON_START, 125_000, TODAY.plusDays(7)),
                        new TermsPayment(PaymentTrigger.AFTER_APPROVAL, 125_001, contentDate.plusDays(7)))));

        assertThat(audit("deal", dealId)).extracting(AuditLog::getAction, AuditLog::getFromState, AuditLog::getToState, AuditLog::getActorId)
                .containsExactly(tuple("opened", null, "NEGOTIATING", UUID.fromString(brand.id())));
        assertThat(audit("contract_terms", first.getId().toString())).extracting(AuditLog::getAction, AuditLog::getToState)
                .containsExactly(tuple("drafted", "DRAFT"));
    }

    @Test
    @DisplayName("FR-14, FR-17: a creator accepts an invitation and gets the deal, at the price they named or the campaign's lower budget")
    void acceptingAnInvitationOpensADeal() throws Exception {
        Account brand = approved("BRAND", "Zain Cafe");
        Account creator = approved("CREATOR", "Ali Eats");
        Account second = approved("CREATOR", "Sara Travels");
        String campaign = campaign(brand, new Spec());

        String priced = JsonPath.read(answer(creator, invited(brand, campaign, creator), "{\"proposedPrice\":350000}")
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(), "$.dealId");
        String unpriced = JsonPath.read(answer(second, invited(brand, campaign, second), null)
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(), "$.dealId");

        assertThat(dealState(priced)).isEqualTo("NEGOTIATING");
        assertThat(one("select price from contract_terms where deal_id = ?::uuid", Long.class, priced)).isEqualTo(350_000);
        assertThat(one("select price from contract_terms where deal_id = ?::uuid", Long.class, unpriced)).isEqualTo(200_000);
        assertThat(one("select edited_by from contract_terms where deal_id = ?::uuid", String.class, priced)).isEqualTo("SYSTEM");
        assertThat(audit("deal", priced)).extracting(AuditLog::getAction, AuditLog::getActorId)
                .containsExactly(tuple("opened", UUID.fromString(creator.id())));
    }

    @Test
    @DisplayName("FR-17: one deal per application: accepting again is refused and opens nothing")
    void oneDealPerApplication() throws Exception {
        Account brand = approved("BRAND", "Zain Cafe");
        Account creator = approved("CREATOR", "Ali Eats");
        String application = applied(creator, campaign(brand, new Spec()));

        decide(brand, application, "accept").andExpect(status().isOk());
        refused(decide(brand, application, "accept"), 409, "invalid_state");

        assertThat(one("select count(*) from deals where application_id = ?::uuid", Integer.class, application)).isOne();
        assertThat(one("select count(*) from contract_terms t join deals d on d.id = t.deal_id where d.application_id = ?::uuid",
                Integer.class, application)).isOne();
    }

    @Test
    @DisplayName("FR-17: the deal's id and state show wherever the application does, and the campaign counts its deals")
    void dealIdIsFilledEverywhere() throws Exception {
        Account brand = approved("BRAND", "Zain Cafe");
        Account creator = approved("CREATOR", "Ali Eats");
        Account waiting = approved("CREATOR", "Sara Travels");
        String campaign = campaign(brand, new Spec());
        applied(waiting, campaign);
        String dealId = dealBetween(brand, creator, campaign, 250_000);

        mvc.perform(get("/api/v1/me/applications").header(HttpHeaders.AUTHORIZATION, creator.auth()))
                .andExpect(jsonPath("$.rows[0].application.dealId").value(dealId))
                .andExpect(jsonPath("$.rows[0].dealState").value("negotiating"));
        mvc.perform(get("/api/v1/me/applications").header(HttpHeaders.AUTHORIZATION, waiting.auth()))
                .andExpect(jsonPath("$.rows[0].application.dealId").doesNotExist())
                .andExpect(jsonPath("$.rows[0].dealState").doesNotExist());
        detail(creator, campaign).andExpect(jsonPath("$.myApplication.dealId").value(dealId));
        mvc.perform(get("/api/v1/campaigns").header(HttpHeaders.AUTHORIZATION, creator.auth()))
                .andExpect(jsonPath("$.items[0].myApplication.dealId").value(dealId));
        applicants(brand, campaign)
                .andExpect(jsonPath("$.items[?(@.application.state == 'accepted')].application.dealId").value(dealId))
                .andExpect(jsonPath("$.counts.deals").value(1))
                .andExpect(jsonPath("$.counts.dealsInProgress").value(1));
        detail(brand, campaign).andExpect(jsonPath("$.counts.deals").value(1))
                .andExpect(jsonPath("$.counts.dealsInProgress").value(1));
        mvc.perform(get("/api/v1/me/campaigns").header(HttpHeaders.AUTHORIZATION, brand.auth()))
                .andExpect(jsonPath("$.rows[0].counts.deals").value(1))
                .andExpect(jsonPath("$.rows[0].counts.dealsInProgress").value(1));

        asSystem("update deals set state = 'CANCELLED', cancelled_at = now() where id = ?::uuid", dealId);
        detail(brand, campaign).andExpect(jsonPath("$.counts.deals").value(1))
                .andExpect(jsonPath("$.counts.dealsInProgress").value(0));
        mvc.perform(get("/api/v1/me/applications").header(HttpHeaders.AUTHORIZATION, creator.auth()))
                .andExpect(jsonPath("$.rows[0].dealState").value("cancelled"));
    }

    @Test
    @DisplayName("FR-17: every application accepted before deals existed gets its deal and first terms once, by system code")
    void backfillOpensDealsForEarlierAcceptances() throws Exception {
        Account brand = approved("BRAND", "Zain Cafe");
        Account creator = approved("CREATOR", "Ali Eats");
        Account invitee = approved("CREATOR", "Sara Travels");
        Account pending = approved("CREATOR", "Omar Cooks");
        String campaign = campaign(brand, new Spec());
        String withDeal = applied(approved("CREATOR", "Noor Bakes"), campaign);
        decide(brand, withDeal, "accept").andExpect(status().isOk());
        String applied = applied(pending, campaign);
        // Other test classes leave accepted applications made by SQL behind.
        backfill.backfill();
        String earlier = one("""
                insert into applications (campaign_id, creator_profile_id, state, pitch, proposed_price, decided_at, seen_by_brand)
                values (?::uuid, ?::uuid, 'ACCEPTED', 'Pitch', 300001, now(), true) returning id::text
                """, String.class, campaign, creatorProfileId(creator));
        String earlierInvitation = one("""
                insert into applications (campaign_id, creator_profile_id, state, origin, proposed_price, decided_at, seen_by_brand)
                values (?::uuid, ?::uuid, 'ACCEPTED', 'INVITATION', 200000, now(), true) returning id::text
                """, String.class, campaign, creatorProfileId(invitee));

        assertThat(backfill.backfill()).isEqualTo(2);
        assertThat(backfill.backfill()).isZero();

        for (String application : new String[] {withDeal, earlier, earlierInvitation}) {
            assertThat(one("select count(*) from deals where application_id = ?::uuid and state = 'NEGOTIATING'",
                    Integer.class, application)).isOne();
        }
        assertThat(one("select count(*) from deals where application_id = ?::uuid", Integer.class, applied)).isZero();
        String dealId = one("select id::text from deals where application_id = ?::uuid", String.class, earlier);
        ContractTerms first = RlsContext.asSystem(tx, () -> termsRows.findByDealIdOrderByVersionDesc(UUID.fromString(dealId))).get(0);
        assertThat(first.getVersion()).isEqualTo(1);
        assertThat(first.getEditedBy()).isEqualTo(TermsEditor.SYSTEM);
        assertThat(first.content().price()).isEqualTo(300_001);
        assertThat(first.content().payments()).extracting(TermsPayment::amount).containsExactly(150_000L, 150_001L);
        assertThat(audit("deal", dealId)).extracting(AuditLog::getAction, AuditLog::getToState, AuditLog::getActorId)
                .containsExactly(tuple("opened", "NEGOTIATING", null));
        mvc.perform(get("/api/v1/me/applications").header(HttpHeaders.AUTHORIZATION, creator.auth()))
                .andExpect(jsonPath("$.rows[0].application.dealId").value(dealId))
                .andExpect(jsonPath("$.rows[0].dealState").value("negotiating"));
    }

    @Test
    @DisplayName("FR-17: a price of one dinar makes a single payment, and a campaign's types each get a platform that offers them")
    void firstDraftEdges() {
        iq.wasla.campaigns.Campaign campaign = new iq.wasla.campaigns.Campaign(UUID.randomUUID(), "Eid sweets box");
        campaign.editDates(TODAY.plusDays(5), TODAY.plusDays(15));
        campaign.editTerms(java.util.Set.of(Platform.YOUTUBE, Platform.INSTAGRAM), java.util.Set.of(DeliverableFormat.VIDEO, DeliverableFormat.POST),
                1L, 2L, List.of("food"), "IQ", 0);

        TermsContent draft = DealOpening.firstDraft(campaign, 1, TODAY);

        assertThat(draft.payments()).containsExactly(new TermsPayment(PaymentTrigger.AFTER_APPROVAL, 1, TODAY.plusDays(22)));
        assertThat(draft.deliverables()).extracting(TermsDeliverable::type, TermsDeliverable::platform)
                .containsExactly(tuple(DeliverableFormat.POST, Platform.INSTAGRAM), tuple(DeliverableFormat.VIDEO, Platform.YOUTUBE));
    }

    private String invited(Account brand, String campaignId, Account creator) throws Exception {
        return JsonPath.read(mvc.perform(post("/api/v1/me/campaigns/" + campaignId + "/invitations")
                        .header(HttpHeaders.AUTHORIZATION, brand.auth()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"creatorId\":\"" + creatorProfileId(creator) + "\"}"))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.id");
    }

    private org.springframework.test.web.servlet.ResultActions answer(Account creator, String applicationId, String body) throws Exception {
        var request = post("/api/v1/me/applications/" + applicationId + "/accept-invitation")
                .header(HttpHeaders.AUTHORIZATION, creator.auth());
        return mvc.perform(body == null ? request : request.contentType(MediaType.APPLICATION_JSON).content(body));
    }
}
