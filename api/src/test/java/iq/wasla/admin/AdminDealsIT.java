package iq.wasla.admin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.sql.Timestamp;
import java.util.List;
import java.util.UUID;

import com.jayway.jsonpath.JsonPath;

import iq.wasla.campaigns.CampaignRules;
import iq.wasla.deals.DealsIntegrationTest;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** PRD AD2, FR-03: the admin's deals list and the deal an admin reads (THE-23 AD-03). */
class AdminDealsIT extends DealsIntegrationTest {

    @Test
    @DisplayName("PRD AD2: every deal, disputed first and the longest waiting first, then the newest; filtered by state, by disputes only and by text")
    void listsOrdersAndFilters() throws Exception {
        Account admin = admin("Huda Admin");
        Account brand = approved("BRAND", "Zain Cafe");
        Spec spec = new Spec();
        spec.title = "Qaysari launch " + UUID.randomUUID();
        String campaign = campaign(brand, spec);
        Account ali = approved("CREATOR", "Ali Eats");
        Account sara = approved("CREATOR", "Sara Travels");
        Account omar = approved("CREATOR", "Omar Cooks");
        Account noor = approved("CREATOR", "Noor Styles");
        String older = dealBetween(brand, ali, campaign, 250_000);
        String newer = dealBetween(brand, sara, campaign, 250_000);
        lock(brand, sara, newer);
        String waitingLonger = dealBetween(brand, omar, campaign, 250_000);
        lock(brand, omar, waitingLonger);
        String waitingLess = dealBetween(brand, noor, campaign, 250_000);
        lock(brand, noor, waitingLess);
        raiseDispute(brand, waitingLess, REASON).andExpect(status().isOk());
        raiseDispute(omar, waitingLonger, REASON).andExpect(status().isOk());
        raisedDaysAgo(waitingLess, 2);
        raisedDaysAgo(waitingLonger, 5);

        String all = adminGet(admin, "deals").andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        List<String> ids = JsonPath.read(all, "$[*].deal.id");
        assertThat(ids).containsSubsequence(waitingLonger, waitingLess, newer, older);
        List<String> states = JsonPath.read(all, "$[*].deal.state");
        assertThat(states.subList(0, states.lastIndexOf("disputed") + 1)).containsOnly("disputed");
        assertThat(JsonPath.<List<Integer>>read(all, "$[?(@.deal.id == '%s')].disputeRaisedDaysAgo".formatted(waitingLonger))).containsExactly(5);
        assertThat(JsonPath.<List<Integer>>read(all, "$[?(@.deal.id == '%s')].disputeRaisedDaysAgo".formatted(newer))).containsExactly((Integer) null);
        assertThat(JsonPath.<List<Integer>>read(all, "$[?(@.deal.id == '%s')].unreadMessages".formatted(newer))).containsExactly(0);

        adminGet(admin, "deals", "text", spec.title.toUpperCase()).andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(4)))
                .andExpect(jsonPath("$[0].deal.id").value(waitingLonger))
                .andExpect(jsonPath("$[0].deal.dispute.raisedBy").value("creator"))
                .andExpect(jsonPath("$[0].deal.dispute.reason").value(REASON))
                .andExpect(jsonPath("$[0].campaign.title").value(spec.title))
                .andExpect(jsonPath("$[0].brand.name").value("Zain Cafe"))
                .andExpect(jsonPath("$[0].creator.displayName").value("Omar Cooks"))
                .andExpect(jsonPath("$[0].nextStep").value("with_admin"))
                .andExpect(jsonPath("$[1].deal.id").value(waitingLess))
                .andExpect(jsonPath("$[1].disputeRaisedDaysAgo").value(2))
                .andExpect(jsonPath("$[2].deal.id").value(newer))
                .andExpect(jsonPath("$[3].deal.id").value(older));
        adminGet(admin, "deals", "text", spec.title, "disputesOnly", "true").andExpect(jsonPath("$", hasSize(2)));
        adminGet(admin, "deals", "text", spec.title, "state", "negotiating")
                .andExpect(jsonPath("$", hasSize(1))).andExpect(jsonPath("$[0].deal.id").value(older));
        adminGet(admin, "deals", "text", spec.title, "state", "active", "disputesOnly", "true").andExpect(jsonPath("$", hasSize(0)));
        adminGet(admin, "deals", "text", "no deal has this " + UUID.randomUUID()).andExpect(jsonPath("$", hasSize(0)));
        List<String> byCreator = JsonPath.read(adminGet(admin, "deals", "text", " omar cooks ").andReturn().getResponse()
                .getContentAsString(), "$[*].deal.id");
        assertThat(byCreator).contains(waitingLonger).doesNotContain(waitingLess, newer, older);
        List<String> disputedOnly = JsonPath.read(adminGet(admin, "deals", "state", "disputed").andReturn().getResponse()
                .getContentAsString(), "$[*].deal.state");
        assertThat(disputedOnly).isNotEmpty().containsOnly("disputed");
        refused(adminGet(admin, "deals", "state", "paused"), 400, "validation_failed");
    }

    @Test
    @DisplayName("PRD AD2, FR-03: an admin reads the record the two sides see and may do nothing on it but settle a dispute")
    void readsTheSameRecord() throws Exception {
        Account admin = admin("Huda Admin");
        Account brand = approved("BRAND", "Zain Cafe");
        Account creator = approved("CREATOR", "Ali Eats");
        String dealId = activeDeal(brand, creator);
        submit(creator, deliverable(dealId, 1)).andExpect(status().isOk());
        markPaid(brand, payment(dealId, 1)).andExpect(status().isOk());

        adminGet(admin, "deals/" + dealId).andExpect(status().isOk())
                .andExpect(jsonPath("$.deal.id").value(dealId))
                .andExpect(jsonPath("$.deal.state").value("in_review"))
                .andExpect(jsonPath("$.viewerParty").doesNotExist())
                .andExpect(jsonPath("$.brand.name").value("Zain Cafe"))
                .andExpect(jsonPath("$.creator.displayName").value("Ali Eats"))
                .andExpect(jsonPath("$.terms.price").value(250_000))
                .andExpect(jsonPath("$.deliverables", hasSize(1)))
                .andExpect(jsonPath("$.payments", hasSize(2)))
                .andExpect(jsonPath("$.totals.markedPaid").value(125_000))
                .andExpect(jsonPath("$.can.editTerms").value(false))
                .andExpect(jsonPath("$.can.acceptTerms").value(false))
                .andExpect(jsonPath("$.can.cancel").value(false))
                .andExpect(jsonPath("$.can.sendMessage").value(false))
                .andExpect(jsonPath("$.can.raiseDispute").value(false))
                .andExpect(jsonPath("$.can.withdrawDispute").value(false))
                .andExpect(jsonPath("$.can.settleDispute").value(false))
                .andExpect(jsonPath("$.deliverables[0].can.approve").value(false))
                .andExpect(jsonPath("$.payments[0].can.confirm").value(false));

        raiseDispute(creator, dealId, REASON).andExpect(status().isOk());
        String asAdmin = adminGet(admin, "deals/" + dealId).andExpect(status().isOk())
                .andExpect(jsonPath("$.can.settleDispute").value(true))
                .andExpect(jsonPath("$.can.sendMessage").value(false))
                .andExpect(jsonPath("$.can.withdrawDispute").value(false))
                .andReturn().getResponse().getContentAsString();
        String asBrand = deal(brand, dealId).andExpect(jsonPath("$.can.settleDispute").value(false))
                .andReturn().getResponse().getContentAsString();
        for (String path : new String[] {"$.deal", "$.terms", "$.totals", "$.campaign", "$.deliverables[0].state", "$.payments[0].state"}) {
            assertThat(JsonPath.<Object>read(asAdmin, path)).isEqualTo(JsonPath.<Object>read(asBrand, path));
        }
        messages(admin, dealId).andExpect(status().isOk());
        send(admin, dealId, "From the admin").andExpect(status().isForbidden());

        refused(adminGet(admin, "deals/" + UUID.randomUUID()), 404, "deal_not_found");
        refused(adminGet(admin, "deals/not-an-id"), 404, "deal_not_found");
    }

    private void raisedDaysAgo(String dealId, int days) {
        Timestamp at = Timestamp.from(TODAY.minusDays(days).atTime(12, 0).atZone(CampaignRules.BAGHDAD).toInstant());
        asSystem("update deals set dispute_raised_at = ? where id = ?::uuid", at, dealId);
        asSystem("update deal_disputes set raised_at = ? where deal_id = ?::uuid", at, dealId);
    }
}
