package iq.wasla.admin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import iq.wasla.common.audit.AuditLog;
import iq.wasla.deals.DealsIntegrationTest;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

/** FR-09, FR-03: an admin closes any open campaign with a note its brand reads (THE-23 AD-06). */
class AdminCampaignCloseIT extends DealsIntegrationTest {

    private static final String NOTE = "The brief asks creators for their ID numbers, which Wasla does not allow.";

    @Test
    @DisplayName("FR-09: an admin closes an open campaign with a note; the brand is told with the note, reads it on the campaign, and still decides on its applicants")
    void closesAnOpenCampaignWithANote() throws Exception {
        Account admin = admin("Huda Admin");
        Account brand = approved("BRAND", "Zain Cafe");
        Account creator = approved("CREATOR", "Ali Eats");
        String campaign = campaign(brand, new Spec());
        String application = applied(creator, campaign);

        close(admin, campaign, "  " + NOTE + "  ").andExpect(status().isOk())
                .andExpect(jsonPath("$.state").value("closed"))
                .andExpect(jsonPath("$.closedAt").isNotEmpty())
                .andExpect(jsonPath("$.closingNote").value(NOTE));

        detail(brand, campaign).andExpect(status().isOk()).andExpect(jsonPath("$.campaign.closingNote").value(NOTE));
        assertThat(audit("campaign", campaign)).extracting(AuditLog::getAction, AuditLog::getFromState, AuditLog::getToState,
                        row -> String.valueOf(row.getActorId()))
                .containsExactly(tuple("closed_by_admin", "OPEN", "CLOSED", admin.id()));
        assertThat(one("""
                select params ->> 'detail' from notifications
                where user_id = ?::uuid and campaign_id = ?::uuid and kind = 'campaign_closed_by_admin'
                """, String.class, brand.id(), campaign)).isEqualTo(NOTE);
        assertThat(one("select count(*) from notifications where kind = 'campaign_closed_by_admin' and campaign_id = ?::uuid",
                Integer.class, campaign)).isEqualTo(1);
        apply(approved("CREATOR", "Sara Travels"), campaign, "{\"pitch\":\"I would love to.\",\"proposedPrice\":200000}")
                .andExpect(status().is4xxClientError());
        decide(brand, application, "shortlist").andExpect(status().isOk());
        decide(brand, application, "accept").andExpect(status().isOk()).andExpect(jsonPath("$.dealId").isNotEmpty());
    }

    @Test
    @DisplayName("FR-09: only an open campaign is closed (409 invalid_state for a draft, a closed or a completed one), the note is required, and a brand's own close carries none")
    void onlyOpenAndOnlyWithANote() throws Exception {
        Account admin = admin("Huda Admin");
        Account brand = approved("BRAND", "Zain Cafe");
        String open = campaign(brand, new Spec());
        Spec draftSpec = new Spec();
        draftSpec.state = "DRAFT";
        String draft = campaign(brand, draftSpec);
        Spec closedSpec = new Spec();
        closedSpec.state = "CLOSED";
        String closed = campaign(brand, closedSpec);

        refused(close(admin, open, null), 400, "note_required");
        refused(close(admin, open, "   "), 400, "note_required");
        refused(close(admin, open, "x".repeat(1001)), 400, "note_too_long");
        mvc.perform(post("/api/v1/admin/campaigns/" + open + "/close").header(HttpHeaders.AUTHORIZATION, admin.auth()))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("note_required"));
        assertThat(campaignState(open)).isEqualTo("OPEN");
        refused(close(admin, draft, NOTE), 409, "invalid_state");
        refused(close(admin, closed, NOTE), 409, "invalid_state");
        refused(close(admin, java.util.UUID.randomUUID().toString(), NOTE), 404, "campaign_not_found");
        close(brand, open, NOTE).andExpect(status().isForbidden());
        close(approved("CREATOR", "Ali Eats"), open, NOTE).andExpect(status().isForbidden());
        assertThat(one("select closing_note is null from campaigns where id = ?::uuid", Boolean.class, closed)).isTrue();

        mvc.perform(post("/api/v1/me/campaigns/" + open + "/close").header(HttpHeaders.AUTHORIZATION, brand.auth()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.closingNote").doesNotExist());
        refused(close(admin, open, NOTE), 409, "invalid_state");
        assertThat(one("select count(*) from notifications where kind = 'campaign_closed_by_admin' and campaign_id = ?::uuid",
                Integer.class, open)).isZero();
    }

    private ResultActions close(Account account, String campaignId, String note) throws Exception {
        return mvc.perform(post("/api/v1/admin/campaigns/" + campaignId + "/close").header(HttpHeaders.AUTHORIZATION, account.auth())
                .contentType(MediaType.APPLICATION_JSON).content(note == null ? "{}" : "{\"note\":\"" + note + "\"}"));
    }
}
