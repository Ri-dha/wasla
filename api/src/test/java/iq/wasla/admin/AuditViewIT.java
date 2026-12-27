package iq.wasla.admin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.jayway.jsonpath.JsonPath;

import iq.wasla.deals.DealsIntegrationTest;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;

/** PRD AD2, FR-03: the history of one deal, campaign or user: who, from, to, when (THE-23 AD-07). */
class AuditViewIT extends DealsIntegrationTest {

    @Test
    @DisplayName("PRD AD2: a deal's history lists its moves and those of its terms, deliverables and payments, oldest first, each with who did it, or the system")
    void aDealsHistory() throws Exception {
        Account admin = admin("Huda Admin");
        Account brand = approved("BRAND", "Zain Cafe");
        Account creator = approved("CREATOR", "Ali Eats");
        String dealId = activeDeal(brand, creator);
        raiseDispute(creator, dealId, REASON).andExpect(status().isOk());
        settle(admin, dealId, "return_to_active", "Carry on.").andExpect(status().isOk());
        finish(brand, creator, dealId);

        String history = adminGet(admin, "audit", "entityType", "deal", "entityId", dealId).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        List<String> times = JsonPath.read(history, "$[*].at");
        assertThat(times.stream().map(Instant::parse).toList()).isSorted();
        assertThat(JsonPath.<List<String>>read(history, "$[?(@.entityType == 'deal')].action")).containsSubsequence(
                "started", "dispute_raised", "dispute_settled_return_to_active", "completed");
        assertThat(JsonPath.<List<String>>read(history, "$[*].entityType"))
                .contains("deal", "contract_terms", "deliverable", "payment")
                .containsOnly("deal", "contract_terms", "deliverable", "payment");
        assertThat(JsonPath.<List<Object>>read(history, "$[?(@.action == 'dispute_raised')]")).hasSize(1);
        String raised = "$[?(@.action == 'dispute_raised')]";
        assertThat(JsonPath.<List<String>>read(history, raised + ".actorName")).containsExactly("Ali Eats");
        assertThat(JsonPath.<List<String>>read(history, raised + ".actorId")).containsExactly(creator.id());
        assertThat(JsonPath.<List<String>>read(history, raised + ".actorRole")).containsExactly("creator");
        assertThat(JsonPath.<List<String>>read(history, raised + ".from")).containsExactly("ACTIVE");
        assertThat(JsonPath.<List<String>>read(history, raised + ".to")).containsExactly("DISPUTED");
        assertThat(JsonPath.<List<String>>read(history, raised + ".entityId")).containsExactly(dealId);
        String settled = "$[?(@.action == 'dispute_settled_return_to_active')]";
        assertThat(JsonPath.<List<String>>read(history, settled + ".actorName")).containsExactly("Huda Admin");
        assertThat(JsonPath.<List<String>>read(history, settled + ".actorRole")).containsExactly("admin");
        String completed = "$[?(@.action == 'completed')]";
        assertThat(JsonPath.<List<String>>read(history, completed + ".actorName")).containsExactly("system");
        assertThat(JsonPath.<List<String>>read(history, completed + ".actorId")).containsExactly((String) null);
        assertThat(JsonPath.<List<String>>read(history, "$[?(@.entityType == 'payment' && @.action == 'marked_paid')].actorName"))
                .containsExactly("Zain Cafe", "Zain Cafe");

        // Another deal's rows stay out.
        String other = activeDeal(brand, approved("CREATOR", "Sara Travels"));
        adminGet(admin, "audit", "entityType", "deal", "entityId", other)
                .andExpect(jsonPath("$[?(@.action == 'dispute_raised')]", hasSize(0)));
    }

    @Test
    @DisplayName("PRD AD2, FR-03: a campaign's and a user's history, the kinds it is limited to, and admins only")
    void aCampaignsAndAUsersHistory() throws Exception {
        Account admin = admin("Huda Admin");
        Account brand = approved("BRAND", "Zain Cafe");
        String campaign = campaign(brand, new Spec());
        mvc.perform(post("/api/v1/admin/campaigns/" + campaign + "/close").header(HttpHeaders.AUTHORIZATION, admin.auth())
                .contentType(MediaType.APPLICATION_JSON).content("{\"note\":\"Closed for review.\"}")).andExpect(status().isOk());
        mvc.perform(post("/api/v1/admin/users/" + brand.id() + "/suspend").header(HttpHeaders.AUTHORIZATION, admin.auth()))
                .andExpect(status().isOk());

        adminGet(admin, "audit", "entityType", "campaign", "entityId", campaign).andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].action").value("closed_by_admin"))
                .andExpect(jsonPath("$[0].from").value("OPEN"))
                .andExpect(jsonPath("$[0].to").value("CLOSED"))
                .andExpect(jsonPath("$[0].actorName").value("Huda Admin"))
                .andExpect(jsonPath("$[0].at").isNotEmpty());
        adminGet(admin, "audit", "entityType", "USER", "entityId", brand.id()).andExpect(status().isOk())
                .andExpect(jsonPath("$[-1].action").value("suspended"))
                .andExpect(jsonPath("$[-1].entityType").value("user"))
                .andExpect(jsonPath("$[-1].from").value("ACTIVE"))
                .andExpect(jsonPath("$[-1].to").value("SUSPENDED"))
                .andExpect(jsonPath("$[-1].actorId").value(admin.id()));
        adminGet(admin, "audit", "entityType", "campaign", "entityId", UUID.randomUUID().toString()).andExpect(jsonPath("$", hasSize(0)));

        refused(adminGet(admin, "audit", "entityType", "payment", "entityId", campaign), 400, "validation_failed");
        refused(adminGet(admin, "audit", "entityId", campaign), 400, "validation_failed");
        refused(adminGet(admin, "audit", "entityType", "deal", "entityId", "not-an-id"), 400, "validation_failed");
        refused(adminGet(admin, "audit", "entityType", "deal"), 400, "validation_failed");
        adminGet(brand, "audit", "entityType", "campaign", "entityId", campaign).andExpect(status().isForbidden());
    }
}
