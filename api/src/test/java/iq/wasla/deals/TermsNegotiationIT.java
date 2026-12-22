package iq.wasla.deals;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;

import iq.wasla.common.audit.AuditLog;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.ResultActions;

/** PRD D2, FR-03, FR-18, FR-19: both sides edit and accept the terms until they lock (THE-18 D-05, D-06). */
class TermsNegotiationIT extends DealsIntegrationTest {

    @Test
    @DisplayName("FR-03, FR-17: both parties read the new deal with version 1 and what each may do; nobody has accepted")
    void bothPartiesReadTheDeal() throws Exception {
        Account brand = approved("BRAND", "Zain Cafe");
        Account creator = approved("CREATOR", "Ali Eats");
        String campaign = campaign(brand, new Spec());
        String dealId = dealBetween(brand, creator, campaign, 250_000);

        deal(brand, dealId)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.deal.id").value(dealId))
                .andExpect(jsonPath("$.deal.state").value("negotiating"))
                .andExpect(jsonPath("$.deal.campaignId").value(campaign))
                .andExpect(jsonPath("$.deal.brandId").value(brandProfileId(brand)))
                .andExpect(jsonPath("$.deal.creatorId").value(creatorProfileId(creator)))
                .andExpect(jsonPath("$.deal.currentVersion").value(1))
                .andExpect(jsonPath("$.deal.lockedVersion").value(nullValue()))
                .andExpect(jsonPath("$.deal.totalPrice").value(250_000))
                .andExpect(jsonPath("$.deal.revisionsUsed").value(0))
                .andExpect(jsonPath("$.deal.startedAt").value(nullValue()))
                .andExpect(jsonPath("$.campaign.title").value("Eid sweets box"))
                .andExpect(jsonPath("$.brand.name").value("Zain Cafe"))
                .andExpect(jsonPath("$.brand.userId").value(brand.id()))
                .andExpect(jsonPath("$.creator.displayName").value("Ali Eats"))
                .andExpect(jsonPath("$.creator.userId").value(creator.id()))
                .andExpect(jsonPath("$.viewerParty").value("brand"))
                .andExpect(jsonPath("$.nextStep").value("review_terms"))
                .andExpect(jsonPath("$.terms.version").value(1))
                .andExpect(jsonPath("$.terms.dealId").value(dealId))
                .andExpect(jsonPath("$.terms.editedBy").value("system"))
                .andExpect(jsonPath("$.terms.editedByUserId").value(nullValue()))
                .andExpect(jsonPath("$.terms.price").value(250_000))
                .andExpect(jsonPath("$.terms.revisions").value(1))
                .andExpect(jsonPath("$.terms.usageRights").value("organic_repost_3m"))
                .andExpect(jsonPath("$.terms.deliverables", hasSize(1)))
                .andExpect(jsonPath("$.terms.deliverables[0].title").value("1 reel"))
                .andExpect(jsonPath("$.terms.deliverables[0].type").value("reel"))
                .andExpect(jsonPath("$.terms.deliverables[0].platform").value("instagram"))
                .andExpect(jsonPath("$.terms.deliverables[0].dueDate").value(TODAY.plusDays(20).toString()))
                .andExpect(jsonPath("$.terms.payments[0].trigger").value("on_start"))
                .andExpect(jsonPath("$.terms.payments[0].amount").value(125_000))
                .andExpect(jsonPath("$.terms.payments[0].dueDate").value(TODAY.plusDays(7).toString()))
                .andExpect(jsonPath("$.terms.payments[1].trigger").value("after_approval"))
                .andExpect(jsonPath("$.terms.payments[1].dueDate").value(TODAY.plusDays(27).toString()))
                .andExpect(jsonPath("$.terms.acceptedByBrandAt").value(nullValue()))
                .andExpect(jsonPath("$.terms.acceptedByCreatorAt").value(nullValue()))
                .andExpect(jsonPath("$.terms.lockedAt").value(nullValue()))
                .andExpect(jsonPath("$.terms.changes", empty()))
                .andExpect(jsonPath("$.deliverables", empty()))
                .andExpect(jsonPath("$.payments", empty()))
                .andExpect(jsonPath("$.totals.agreed").value(250_000))
                .andExpect(jsonPath("$.totals.owed").value(0))
                .andExpect(jsonPath("$.revisionsLeft").value(1))
                .andExpect(jsonPath("$.can.editTerms").value(true))
                .andExpect(jsonPath("$.can.acceptTerms").value(true))
                .andExpect(jsonPath("$.can.cancel").value(true));
        deal(creator, dealId)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.viewerParty").value("creator"))
                .andExpect(jsonPath("$.nextStep").value("review_terms"))
                .andExpect(jsonPath("$.can.acceptTerms").value(true));
        versions(creator, dealId)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].version").value(1))
                .andExpect(jsonPath("$[0].changes", empty()));
    }

    @Test
    @DisplayName("FR-03: a third brand, a third creator and a signed-out request get 404 or 401 on every deal endpoint; an admin reads and cannot act")
    void othersAreRefused() throws Exception {
        Account brand = approved("BRAND", "Zain Cafe");
        Account creator = approved("CREATOR", "Ali Eats");
        String dealId = dealBetween(brand, creator);

        for (Account stranger : new Account[] {approved("BRAND", "Other Cafe"), approved("CREATOR", "Sara Travels")}) {
            refused(deal(stranger, dealId), 404, "deal_not_found");
            refused(versions(stranger, dealId), 404, "deal_not_found");
            refused(edit(stranger, dealId, terms(300_000)), 404, "deal_not_found");
            refused(accept(stranger, dealId, 1), 404, "deal_not_found");
            refused(cancel(stranger, dealId), 404, "deal_not_found");
        }
        refused(deal(brand, UUID.randomUUID().toString()), 404, "deal_not_found");
        refused(deal(brand, "not-an-id"), 404, "deal_not_found");
        refused(accept(brand, dealId, 0), 409, "stale_version");
        mvc.perform(post("/api/v1/deals/" + dealId + "/terms/one/accept").header(HttpHeaders.AUTHORIZATION, brand.auth()))
                .andExpect(status().isNotFound());

        Account admin = new Account("", adminAuth());
        deal(admin, dealId)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.viewerParty").value(nullValue()))
                .andExpect(jsonPath("$.nextStep").value("review_terms"))
                .andExpect(jsonPath("$.can.editTerms").value(false))
                .andExpect(jsonPath("$.can.acceptTerms").value(false))
                .andExpect(jsonPath("$.can.cancel").value(false));
        versions(admin, dealId).andExpect(status().isOk()).andExpect(jsonPath("$", hasSize(1)));
        edit(admin, dealId, terms(300_000)).andExpect(status().isForbidden());
        accept(admin, dealId, 1).andExpect(status().isForbidden());
        cancel(admin, dealId).andExpect(status().isForbidden());

        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/api/v1/deals/" + dealId))
                .andExpect(status().isUnauthorized());
        mvc.perform(post("/api/v1/deals/" + dealId + "/cancel")).andExpect(status().isUnauthorized());
        assertThat(dealState(dealId)).isEqualTo("NEGOTIATING");
        assertThat(one("select count(*) from contract_terms where deal_id = ?::uuid", Integer.class, dealId)).isOne();
    }

    @Test
    @DisplayName("FR-18: an edit saves a new version accepted by its editor, clears the other side's acceptance, and lists what changed")
    void anEditMakesANewVersion() throws Exception {
        Account brand = approved("BRAND", "Zain Cafe");
        Account creator = approved("CREATOR", "Ali Eats");
        String dealId = dealBetween(brand, creator);
        accept(creator, dealId, 1)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.deal.state").value("negotiating"))
                .andExpect(jsonPath("$.terms.acceptedByCreatorAt").isNotEmpty())
                .andExpect(jsonPath("$.terms.acceptedByBrandAt").value(nullValue()))
                .andExpect(jsonPath("$.terms.lockedAt").value(nullValue()))
                .andExpect(jsonPath("$.nextStep").value("waiting_for_other_side"))
                .andExpect(jsonPath("$.can.acceptTerms").value(false))
                .andExpect(jsonPath("$.can.editTerms").value(true));

        edit(brand, dealId, terms(300_000))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.version").value(2))
                .andExpect(jsonPath("$.dealId").value(dealId))
                .andExpect(jsonPath("$.price").value(300_000))
                .andExpect(jsonPath("$.revisions").value(2))
                .andExpect(jsonPath("$.usageRights").value("paid_ads_3m"))
                .andExpect(jsonPath("$.deliverables[0].title").value("Unboxing reel"))
                .andExpect(jsonPath("$.payments[0].amount").value(150_000))
                .andExpect(jsonPath("$.editedBy").value("brand"))
                .andExpect(jsonPath("$.editedByUserId").value(brand.id()))
                .andExpect(jsonPath("$.acceptedByBrandAt").isNotEmpty())
                .andExpect(jsonPath("$.acceptedByCreatorAt").value(nullValue()))
                .andExpect(jsonPath("$.lockedAt").value(nullValue()))
                .andExpect(jsonPath("$.changes[?(@.field == 'price')].from").value("250000"))
                .andExpect(jsonPath("$.changes[?(@.field == 'price')].to").value("300000"))
                .andExpect(jsonPath("$.changes[?(@.field == 'revisions')].to").value("2"))
                .andExpect(jsonPath("$.changes[?(@.field == 'usageRights')].from").value("organic_repost_3m"))
                .andExpect(jsonPath("$.changes[?(@.field == 'usageRights')].to").value("paid_ads_3m"))
                .andExpect(jsonPath("$.changes[?(@.field == 'deliverables')].from").value("1"))
                .andExpect(jsonPath("$.changes[?(@.field == 'payments')].to").value("2"));

        deal(creator, dealId)
                .andExpect(jsonPath("$.deal.currentVersion").value(2))
                .andExpect(jsonPath("$.deal.totalPrice").value(300_000))
                .andExpect(jsonPath("$.terms.version").value(2))
                .andExpect(jsonPath("$.terms.acceptedByCreatorAt").value(nullValue()))
                .andExpect(jsonPath("$.terms.changes[0].field").value("price"))
                .andExpect(jsonPath("$.nextStep").value("review_terms"))
                .andExpect(jsonPath("$.can.acceptTerms").value(true))
                .andExpect(jsonPath("$.totals.agreed").value(300_000))
                .andExpect(jsonPath("$.revisionsLeft").value(2));
        deal(brand, dealId)
                .andExpect(jsonPath("$.nextStep").value("waiting_for_other_side"))
                .andExpect(jsonPath("$.can.acceptTerms").value(false));
        versions(brand, dealId)
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[0].version").value(2))
                .andExpect(jsonPath("$[0].changes", hasSize(5)))
                .andExpect(jsonPath("$[1].version").value(1))
                .andExpect(jsonPath("$[1].acceptedByCreatorAt").isNotEmpty())
                .andExpect(jsonPath("$[1].changes", empty()));

        String second = one("select id::text from contract_terms where deal_id = ?::uuid and version = 2", String.class, dealId);
        assertThat(audit("contract_terms", second)).extracting(AuditLog::getAction, AuditLog::getToState, AuditLog::getActorId)
                .containsExactly(tuple("edited", "DRAFT", UUID.fromString(brand.id())));
    }

    @Test
    @DisplayName("FR-18: a moved due date is listed with its deliverable, and a schedule that follows the price is not listed twice")
    void changesNameTheDeliverable() throws Exception {
        Account brand = approved("BRAND", "Zain Cafe");
        Account creator = approved("CREATOR", "Ali Eats");
        String dealId = dealBetween(brand, creator);
        edit(creator, dealId, terms(250_000, TODAY.plusDays(20).toString(), 1, "organic_repost_3m")).andExpect(status().isCreated());

        edit(brand, dealId, terms(250_000, TODAY.plusDays(25).toString(), 1, "organic_repost_3m"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.version").value(3))
                .andExpect(jsonPath("$.changes", hasSize(1)))
                .andExpect(jsonPath("$.changes[0].field").value("deliverableDueDate"))
                .andExpect(jsonPath("$.changes[0].subject").value("Unboxing reel"))
                .andExpect(jsonPath("$.changes[0].from").value(TODAY.plusDays(20).toString()))
                .andExpect(jsonPath("$.changes[0].to").value(TODAY.plusDays(25).toString()));
        edit(creator, dealId, terms(260_000, TODAY.plusDays(25).toString(), 1, "organic_repost_3m"))
                .andExpect(jsonPath("$.editedBy").value("creator"))
                .andExpect(jsonPath("$.acceptedByCreatorAt").isNotEmpty())
                .andExpect(jsonPath("$.acceptedByBrandAt").value(nullValue()))
                .andExpect(jsonPath("$.changes", hasSize(1)))
                .andExpect(jsonPath("$.changes[0].field").value("price"));
    }

    @Test
    @DisplayName("FR-19: accepting an older version answers stale_version and accepts nothing")
    void acceptingAnOldVersionIsRefused() throws Exception {
        Account brand = approved("BRAND", "Zain Cafe");
        Account creator = approved("CREATOR", "Ali Eats");
        String dealId = dealBetween(brand, creator);
        edit(brand, dealId, terms(300_000)).andExpect(status().isCreated());

        refused(accept(creator, dealId, 1), 409, "stale_version");
        refused(accept(creator, dealId, 3), 409, "stale_version");

        deal(creator, dealId).andExpect(jsonPath("$.terms.acceptedByCreatorAt").value(nullValue()))
                .andExpect(jsonPath("$.deal.state").value("negotiating"));
        assertThat(one("select count(*) from contract_terms where deal_id = ?::uuid and accepted_by_creator_at is not null",
                Integer.class, dealId)).isZero();
    }

    @Test
    @DisplayName("FR-19: when both have accepted the newest version it locks, the deal becomes active and starts, and each step is audited")
    void bothAcceptingLocksAndStarts() throws Exception {
        Account brand = approved("BRAND", "Zain Cafe");
        Account creator = approved("CREATOR", "Ali Eats");
        String dealId = dealBetween(brand, creator);
        edit(brand, dealId, terms(300_000)).andExpect(status().isCreated());
        accept(brand, dealId, 2).andExpect(status().isOk()).andExpect(jsonPath("$.deal.state").value("negotiating"));

        accept(creator, dealId, 2)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.deal.state").value("active"))
                .andExpect(jsonPath("$.deal.currentVersion").value(2))
                .andExpect(jsonPath("$.deal.lockedVersion").value(2))
                .andExpect(jsonPath("$.deal.startedAt").isNotEmpty())
                .andExpect(jsonPath("$.terms.version").value(2))
                .andExpect(jsonPath("$.terms.lockedAt").isNotEmpty())
                .andExpect(jsonPath("$.terms.acceptedByBrandAt").isNotEmpty())
                .andExpect(jsonPath("$.terms.acceptedByCreatorAt").isNotEmpty())
                .andExpect(jsonPath("$.can.editTerms").value(false))
                .andExpect(jsonPath("$.can.acceptTerms").value(false))
                .andExpect(jsonPath("$.can.cancel").value(false));

        versions(brand, dealId)
                .andExpect(jsonPath("$[0].lockedAt").isNotEmpty())
                .andExpect(jsonPath("$[1].lockedAt").value(nullValue()));
        assertThat(audit("deal", dealId)).extracting(AuditLog::getAction, AuditLog::getFromState, AuditLog::getToState, AuditLog::getActorId)
                .containsExactly(tuple("opened", null, "NEGOTIATING", UUID.fromString(brand.id())),
                        tuple("started", "NEGOTIATING", "ACTIVE", UUID.fromString(creator.id())));
        String second = one("select id::text from contract_terms where deal_id = ?::uuid and version = 2", String.class, dealId);
        assertThat(audit("contract_terms", second)).extracting(AuditLog::getAction, AuditLog::getFromState, AuditLog::getToState, AuditLog::getActorId)
                .containsExactly(tuple("edited", null, "DRAFT", UUID.fromString(brand.id())),
                        tuple("accepted", "DRAFT", "LOCKED", UUID.fromString(creator.id())));
    }

    @Test
    @DisplayName("FR-19: no edit and no acceptance after the lock: both answer invalid_state and the locked version stays the newest")
    void nothingChangesAfterTheLock() throws Exception {
        Account brand = approved("BRAND", "Zain Cafe");
        Account creator = approved("CREATOR", "Ali Eats");
        String dealId = dealBetween(brand, creator);
        lock(brand, creator, dealId);

        for (Account party : new Account[] {brand, creator}) {
            refused(edit(party, dealId, terms(300_000)), 409, "invalid_state");
            refused(accept(party, dealId, 1), 409, "invalid_state");
        }
        versions(creator, dealId).andExpect(jsonPath("$", hasSize(1))).andExpect(jsonPath("$[0].price").value(250_000));
    }

    @Test
    @DisplayName("FR-19: accepting twice changes nothing, and one side alone never locks")
    void acceptingTwiceIsHarmless() throws Exception {
        Account brand = approved("BRAND", "Zain Cafe");
        Account creator = approved("CREATOR", "Ali Eats");
        String dealId = dealBetween(brand, creator);

        accept(brand, dealId, 1).andExpect(status().isOk());
        accept(brand, dealId, 1).andExpect(status().isOk())
                .andExpect(jsonPath("$.deal.state").value("negotiating"))
                .andExpect(jsonPath("$.terms.lockedAt").value(nullValue()));

        String first = one("select id::text from contract_terms where deal_id = ?::uuid", String.class, dealId);
        assertThat(audit("contract_terms", first)).extracting(AuditLog::getAction).containsExactly("drafted", "accepted");
    }

    @Test
    @DisplayName("FR-18: each rule on the terms is checked: at least one deliverable, a whole positive price, 0 to 5 revisions, no past dates, a type its platform offers")
    void eachValidationRule() throws Exception {
        Account brand = approved("BRAND", "Zain Cafe");
        Account creator = approved("CREATOR", "Ali Eats");
        String dealId = dealBetween(brand, creator);
        String good = terms(300_000);
        String yesterday = TODAY.minusDays(1).toString();

        refusedField(edit(brand, dealId, good.replaceFirst("\"deliverables\":\\[.*?]", "\"deliverables\":[]")), "deliverables");
        refusedField(edit(brand, dealId, good.replace("Unboxing reel", " ")), "deliverables.title");
        refusedField(edit(brand, dealId, good.replace("\"type\":\"reel\"", "\"type\":\"video\"")), "deliverables.type");
        refusedField(edit(brand, dealId, good.replace("\"type\":\"reel\"", "\"type\":\"podcast\"")), "deliverables.type");
        refusedField(edit(brand, dealId, good.replace("\"platform\":\"instagram\"", "\"platform\":\"myspace\"")), "deliverables.platform");
        refusedField(edit(brand, dealId, terms(300_000, yesterday, 2, "paid_ads_3m")), "deliverables.dueDate");
        refusedField(edit(brand, dealId, terms(300_000, "30/03/2027", 2, "paid_ads_3m")), "deliverables.dueDate");
        for (String price : new String[] {"0", "-5", "1000.5", "2000000000", "null"}) {
            refusedField(edit(brand, dealId, good.replace("\"price\":300000", "\"price\":" + price)), "price");
        }
        for (int revisions : new int[] {-1, 6}) {
            refusedField(edit(brand, dealId, terms(300_000, TODAY.plusDays(20).toString(), revisions, "paid_ads_3m")), "revisions");
        }
        refusedField(edit(brand, dealId, terms(300_000, TODAY.plusDays(20).toString(), 2, "forever")), "usageRights");
        refusedField(edit(brand, dealId, good.replaceFirst("\"payments\":\\[.*]", "\"payments\":[]")), "payments");
        refusedField(edit(brand, dealId, good.replace("\"trigger\":\"on_start\"", "\"trigger\":\"whenever\"")), "payments.trigger");
        refusedField(edit(brand, dealId, good.replace("\"amount\":150000,\"dueDate\":\"" + TODAY.plusDays(3), "\"amount\":0,\"dueDate\":\"" + TODAY.plusDays(3))), "payments.amount");
        refusedField(edit(brand, dealId, good.replace("\"dueDate\":\"" + TODAY.plusDays(27), "\"dueDate\":\"" + yesterday)), "payments.dueDate");
        refusedField(edit(brand, dealId, "{}"), "deliverables");
        mvc.perform(post("/api/v1/deals/" + dealId + "/terms").header(HttpHeaders.AUTHORIZATION, brand.auth()))
                .andExpect(status().isBadRequest());

        edit(brand, dealId, good.replace("\"price\":300000", "\"price\":300001"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("payments_mismatch"))
                .andExpect(jsonPath("$.fields.payments").isNotEmpty());

        assertThat(one("select count(*) from contract_terms where deal_id = ?::uuid", Integer.class, dealId)).isOne();
        edit(brand, dealId, terms(300_000, TODAY.toString(), 0, "creator_only")).andExpect(status().isCreated());
        edit(creator, dealId, terms(1, TODAY.toString(), 5, "creator_only").replace("{\"trigger\":\"on_start\",\"amount\":0,\"dueDate\":\"" + TODAY.plusDays(3) + "\"},", ""))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.price").value(1))
                .andExpect(jsonPath("$.payments", hasSize(1)));
    }

    @Test
    @DisplayName("FR-18: the dates are judged in Asia/Baghdad: today there is allowed even when UTC is still yesterday")
    void datesCompareInBaghdad() throws Exception {
        Account brand = approved("BRAND", "Zain Cafe");
        Account creator = approved("CREATOR", "Ali Eats");
        String dealId = dealBetween(brand, creator);
        iq.wasla.campaigns.TestClock.setBaghdad(TODAY.plusDays(2) + "T01:30:00");

        refusedField(edit(brand, dealId, terms(300_000, TODAY.plusDays(1).toString(), 2, "paid_ads_3m")
                .replace(TODAY.plusDays(3).toString(), TODAY.plusDays(5).toString())), "deliverables.dueDate");
        edit(brand, dealId, terms(300_000, TODAY.plusDays(2).toString(), 2, "paid_ads_3m")
                .replace(TODAY.plusDays(3).toString(), TODAY.plusDays(5).toString())).andExpect(status().isCreated());
    }

    @Test
    @DisplayName("FR-03: a brand suspended after the deal opened is still shown to the creator, and a suspended creator to the brand")
    void suspendedCounterpart() throws Exception {
        Account brand = approved("BRAND", "Zain Cafe");
        Account creator = approved("CREATOR", "Ali Eats");
        Account secondCreator = approved("CREATOR", "Sara Travels");
        String campaign = campaign(brand, new Spec());
        String first = dealBetween(brand, creator, campaign, 250_000);
        String second = dealBetween(brand, secondCreator, campaign, 260_000);

        asSystem("update users set status = 'SUSPENDED' where id = ?::uuid", secondCreator.id());
        deal(brand, second).andExpect(status().isOk())
                .andExpect(jsonPath("$.creator.displayName").value("Sara Travels"))
                .andExpect(jsonPath("$.campaign.title").value("Eid sweets box"));
        myDeals(brand).andExpect(jsonPath("$.rows", hasSize(2)));

        asSystem("update users set status = 'SUSPENDED' where id = ?::uuid", brand.id());
        deal(creator, first).andExpect(status().isOk())
                .andExpect(jsonPath("$.brand.name").value("Zain Cafe"))
                .andExpect(jsonPath("$.campaign.title").value("Eid sweets box"))
                .andExpect(jsonPath("$.terms.version").value(1));
        versions(creator, first).andExpect(status().isOk());
        myDeals(creator).andExpect(jsonPath("$.rows", hasSize(1)));
    }

    private static void refusedField(ResultActions result, String field) throws Exception {
        result.andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("validation_failed"))
                .andExpect(jsonPath("$.fields['" + field + "']").isNotEmpty());
    }
}
