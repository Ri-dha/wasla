package iq.wasla.admin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.sql.Timestamp;
import java.util.List;

import com.jayway.jsonpath.JsonPath;

import iq.wasla.campaigns.CampaignRules;
import iq.wasla.deals.DealsIntegrationTest;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** PRD AD1, FR-03: the admin's overview, and that nobody else reaches an admin call (THE-23 AD-01). */
class AdminOverviewIT extends DealsIntegrationTest {

    @Test
    @DisplayName("PRD AD1: each number of the overview follows the rows: users by role, campaigns open and in draft, signed contracts against the pilot gate, deals by state, disputes and the oldest one's age, accounts to review")
    void everyNumberFollowsTheRows() throws Exception {
        Account admin = admin("Huda Admin");
        String before = overview(admin);

        Account brand = approved("BRAND", "Zain Cafe");
        Account creator = approved("CREATOR", "Ali Eats");
        Account second = approved("CREATOR", "Sara Travels");
        Account third = approved("CREATOR", "Omar Cooks");
        Account pending = signUp("CREATOR", "Noor Waiting");
        String campaign = campaign(brand, new Spec());
        Spec draft = new Spec();
        draft.state = "DRAFT";
        campaign(brand, draft);
        String negotiating = dealBetween(brand, creator, campaign, 250_000);
        String active = dealBetween(brand, second, campaign, 250_000);
        lock(brand, second, active);
        String disputed = dealBetween(brand, third, campaign, 250_000);
        lock(brand, third, disputed);
        raiseDispute(third, disputed, REASON).andExpect(status().isOk());
        // Older than any dispute another test left behind, so this one sets the age.
        Timestamp longAgo = Timestamp.from(TODAY.minusDays(400).atTime(12, 0).atZone(CampaignRules.BAGHDAD).toInstant());
        asSystem("update deals set dispute_raised_at = ? where id = ?::uuid", longAgo, disputed);
        asSystem("update deal_disputes set raised_at = ? where deal_id = ?::uuid", longAgo, disputed);
        // The admin created after the first reading is not a user the overview counts.
        admin("Second Admin");

        String after = overview(admin);

        assertThat(delta(before, after, "$.users.brands")).isEqualTo(1);
        assertThat(delta(before, after, "$.users.creators")).isEqualTo(4);
        assertThat(delta(before, after, "$.users.total")).isEqualTo(5);
        assertThat(number(after, "$.campaigns.open")).isEqualTo(1);
        assertThat(delta(before, after, "$.campaigns.drafts")).isEqualTo(1);
        assertThat(delta(before, after, "$.signedContracts")).isEqualTo(2);
        assertThat(number(after, "$.pilotGate")).isEqualTo(20);
        assertThat(delta(before, after, "$.dealsByState.negotiating")).isEqualTo(1);
        assertThat(delta(before, after, "$.dealsByState.active")).isEqualTo(1);
        assertThat(delta(before, after, "$.dealsByState.disputed")).isEqualTo(1);
        assertThat(delta(before, after, "$.dealsByState.inReview")).isZero();
        assertThat(delta(before, after, "$.dealsByState.completed")).isZero();
        assertThat(delta(before, after, "$.dealsByState.cancelled")).isZero();
        assertThat(delta(before, after, "$.disputes.open")).isEqualTo(1);
        assertThat(number(after, "$.disputes.open")).isEqualTo(number(after, "$.dealsByState.disputed"));
        assertThat(number(after, "$.disputes.oldestDays")).isEqualTo(400);
        assertThat(JsonPath.<String>read(after, "$.disputesWaiting[0].deal.id")).isEqualTo(disputed);
        assertThat(JsonPath.<String>read(after, "$.disputesWaiting[0].deal.dispute.reason")).isEqualTo(REASON);
        assertThat(JsonPath.<String>read(after, "$.disputesWaiting[0].creator.displayName")).isEqualTo("Omar Cooks");
        assertThat(JsonPath.<List<String>>read(after, "$.disputesWaiting[*].deal.id")).doesNotContain(negotiating, active);
        assertThat(JsonPath.<List<String>>read(after, "$.accountsToReview[*].user.id")).contains(pending.id());
        assertThat(JsonPath.<List<String>>read(before, "$.accountsToReview[*].user.id")).doesNotContain(pending.id());

        // A deleted account leaves the count; a settled dispute leaves the list.
        asSystem("update users set status = 'DELETED', deleted_at = now() where id = ?::uuid", pending.id());
        settle(admin, disputed, "return_to_active", "Carry on.").andExpect(status().isOk());
        String settled = overview(admin);
        assertThat(delta(after, settled, "$.users.creators")).isEqualTo(-1);
        assertThat(delta(after, settled, "$.disputes.open")).isEqualTo(-1);
        assertThat(JsonPath.<List<String>>read(settled, "$.disputesWaiting[*].deal.id")).doesNotContain(disputed);
    }

    @Test
    @DisplayName("FR-03: a brand and a creator get 403 on every admin call, and nobody signed in gets 401")
    void onlyAdminsReachAdminCalls() throws Exception {
        Account brand = approved("BRAND", "Zain Cafe");
        Account creator = approved("CREATOR", "Ali Eats");
        String campaign = campaign(brand, new Spec());
        String dealId = dealBetween(brand, creator, campaign, 250_000);
        lock(brand, creator, dealId);
        raiseDispute(creator, dealId, REASON).andExpect(status().isOk());

        String admin = "/api/v1/admin/";
        for (Account account : new Account[] {brand, creator}) {
            for (MockHttpServletRequestBuilder request : List.of(
                    get(admin + "overview"),
                    get(admin + "deals"),
                    get(admin + "deals").param("disputesOnly", "true"),
                    get(admin + "deals/" + dealId),
                    post(admin + "deals/" + dealId + "/settle").contentType(MediaType.APPLICATION_JSON)
                            .content("{\"outcome\":\"cancel\",\"note\":\"Mine\"}"),
                    post(admin + "campaigns/" + campaign + "/close").contentType(MediaType.APPLICATION_JSON)
                            .content("{\"note\":\"Mine\"}"),
                    get(admin + "audit").param("entityType", "deal").param("entityId", dealId),
                    get(admin + "users"))) {
                mvc.perform(request.header(HttpHeaders.AUTHORIZATION, account.auth())).andExpect(status().isForbidden());
            }
        }
        for (String path : new String[] {"overview", "deals", "deals/" + dealId, "audit?entityType=deal&entityId=" + dealId}) {
            mvc.perform(get(admin + path)).andExpect(status().isUnauthorized());
        }
        assertThat(dealState(dealId)).isEqualTo("DISPUTED");
        assertThat(campaignState(campaign)).isEqualTo("OPEN");
    }

    private String overview(Account admin) throws Exception {
        return adminGet(admin, "overview").andExpect(status().isOk())
                .andExpect(jsonPath("$.users.total").isNumber())
                .andReturn().getResponse().getContentAsString();
    }

    private static long number(String json, String path) {
        return JsonPath.<Number>read(json, path).longValue();
    }

    private static long delta(String before, String after, String path) {
        return number(after, path) - number(before, path);
    }
}
