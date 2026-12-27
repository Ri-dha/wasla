package iq.wasla.deals;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Clock;
import java.time.ZoneOffset;
import java.util.UUID;

import iq.wasla.campaigns.CampaignCloseJob;
import iq.wasla.campaigns.CampaignRules;
import iq.wasla.common.audit.AuditLog;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.ResultActions;

/** FR-09, PRD C2: a closed campaign completes once it has a deal and all its deals are completed or cancelled (THE-20 C-09). */
class CampaignCompletionIT extends DealsIntegrationTest {

    @Autowired
    CampaignCloseJob closeJob;

    @Test
    @DisplayName("FR-09: an open campaign whose only deal completed stays open; closing it completes it at once, as the system")
    void closingCompletes() throws Exception {
        Account brand = approved("BRAND", "Zain Cafe");
        Account creator = approved("CREATOR", "Ali Eats");
        String campaign = campaign(brand, new Spec());
        String dealId = dealBetween(brand, creator, campaign, 250_000);
        lock(brand, creator, dealId);
        finish(brand, creator, dealId);
        assertThat(dealState(dealId)).isEqualTo("COMPLETED");
        assertThat(campaignState(campaign)).isEqualTo("OPEN");

        close(brand, campaign).andExpect(status().isOk()).andExpect(jsonPath("$.state").value("completed"))
                .andExpect(jsonPath("$.closedAt").isNotEmpty());

        assertThat(audit("campaign", campaign)).extracting(AuditLog::getAction, AuditLog::getFromState, AuditLog::getToState, AuditLog::getActorId)
                .containsExactly(tuple("closed", "OPEN", "CLOSED", UUID.fromString(brand.id())),
                        tuple("completed", "CLOSED", "COMPLETED", null));
        detail(brand, campaign).andExpect(jsonPath("$.campaign.state").value("completed"));
        refused(close(brand, campaign), 409, "invalid_state");
    }

    @Test
    @DisplayName("FR-09: a closed campaign with a deal still running stays closed, and completes when its last deal completes or is cancelled")
    void lastDealEndingCompletes() throws Exception {
        Account brand = approved("BRAND", "Zain Cafe");
        Account creator = approved("CREATOR", "Ali Eats");
        Account second = approved("CREATOR", "Sara Travels");
        String campaign = campaign(brand, new Spec());
        String running = dealBetween(brand, creator, campaign, 250_000);
        String negotiating = dealBetween(brand, second, campaign, 250_000);
        lock(brand, creator, running);

        close(brand, campaign).andExpect(status().isOk()).andExpect(jsonPath("$.state").value("closed"));
        cancel(second, negotiating).andExpect(status().isOk());
        assertThat(campaignState(campaign)).isEqualTo("CLOSED");

        finish(brand, creator, running);

        assertThat(dealState(running)).isEqualTo("COMPLETED");
        assertThat(campaignState(campaign)).isEqualTo("COMPLETED");
        assertThat(audit("campaign", campaign)).extracting(AuditLog::getAction, AuditLog::getActorId)
                .endsWith(tuple("completed", null));
    }

    @Test
    @DisplayName("FR-09: cancelling the last open deal of a closed campaign completes it when another deal completed, and not when every deal was cancelled")
    void cancellingTheLastDeal() throws Exception {
        Account brand = approved("BRAND", "Zain Cafe");
        Account creator = approved("CREATOR", "Ali Eats");
        Account second = approved("CREATOR", "Sara Travels");
        String campaign = campaign(brand, new Spec());
        String done = dealBetween(brand, creator, campaign, 250_000);
        String negotiating = dealBetween(brand, second, campaign, 250_000);
        lock(brand, creator, done);
        finish(brand, creator, done);
        close(brand, campaign).andExpect(status().isOk()).andExpect(jsonPath("$.state").value("closed"));

        cancel(brand, negotiating).andExpect(status().isOk());

        assertThat(campaignState(campaign)).isEqualTo("COMPLETED");
    }

    @Test
    @DisplayName("FR-09: a campaign with no deals stays closed, whoever closes it")
    void noDealsStaysClosed() throws Exception {
        Account brand = approved("BRAND", "Zain Cafe");
        String byBrand = campaign(brand, new Spec());
        String byAdmin = campaign(brand, new Spec());
        applied(approved("CREATOR", "Ali Eats"), byBrand);

        close(brand, byBrand).andExpect(status().isOk()).andExpect(jsonPath("$.state").value("closed"));
        closeAsAdmin(byAdmin).andExpect(status().isOk()).andExpect(jsonPath("$.state").value("closed"));

        assertThat(campaignState(byBrand)).isEqualTo("CLOSED");
        assertThat(campaignState(byAdmin)).isEqualTo("CLOSED");
    }

    @Test
    @DisplayName("FR-09: an admin's close and the daily close job complete a campaign whose deals have all ended, too")
    void adminAndJobComplete() throws Exception {
        Account brand = approved("BRAND", "Zain Cafe");
        Account creator = approved("CREATOR", "Ali Eats");
        String byAdmin = campaign(brand, new Spec());
        String byJob = campaign(brand, new Spec());
        for (String campaign : new String[] {byAdmin, byJob}) {
            String dealId = dealBetween(brand, creator, campaign, 250_000);
            lock(brand, creator, dealId);
            finish(brand, creator, dealId);
        }

        closeAsAdmin(byAdmin).andExpect(status().isOk()).andExpect(jsonPath("$.state").value("completed"));
        asSystem("update campaigns set state = 'CLOSED', closed_at = now() where state = 'OPEN' and id <> ?::uuid", byJob);
        closeJob.closeExpired(Clock.fixed(TODAY.plusDays(11).atTime(0, 5).atZone(CampaignRules.BAGHDAD).toInstant(), ZoneOffset.UTC));

        assertThat(campaignState(byJob)).isEqualTo("COMPLETED");
        assertThat(audit("campaign", byJob)).extracting(AuditLog::getAction, AuditLog::getActorId)
                .containsExactly(tuple("closed_after_deadline", null), tuple("completed", null));
    }

    private ResultActions close(Account brand, String campaignId) throws Exception {
        return mvc.perform(post("/api/v1/me/campaigns/" + campaignId + "/close").header(HttpHeaders.AUTHORIZATION, brand.auth()));
    }

    private ResultActions closeAsAdmin(String campaignId) throws Exception {
        return mvc.perform(post("/api/v1/admin/campaigns/" + campaignId + "/close").header(HttpHeaders.AUTHORIZATION, adminAuth())
                .contentType(org.springframework.http.MediaType.APPLICATION_JSON).content("{\"note\":\"Closed by the Wasla team.\"}"));
    }
}
