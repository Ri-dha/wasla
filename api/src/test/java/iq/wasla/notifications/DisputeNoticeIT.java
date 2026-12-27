package iq.wasla.notifications;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;

/** FR-24, FR-09, FR-30: the notices and emails of a dispute and of a campaign an admin closed (THE-23). */
class DisputeNoticeIT extends NotificationsIntegrationTest {

    private static final String NOTE = "The reel shows the product. The deal ends here.";

    @Test
    @DisplayName("FR-24, FR-30: a raised dispute is emailed to the other side and to every admin, whose email has no switch; a settled one to both sides with the admin's note")
    void raisedAndSettled() throws Exception {
        Account brand = approved("BRAND", "Zain Cafe");
        Account creator = approved("CREATOR", "Ali Eats");
        Account admin = admin("Huda Admin");
        speak(admin, "en");
        String dealId = activeDeal(brand, creator);
        emailsTo(brand);
        mail.sent.clear();

        raiseDispute(creator, dealId, REASON).andExpect(status().isOk());

        RecordingMail.Sent toBrand = onlyEmailTo(brand);
        assertThat(toBrand.subject()).contains("Ali Eats").contains("dispute");
        assertThat(toBrand.text()).contains("http://localhost:3000/en/deals/" + dealId + "\n").contains("/settings#email-notices");
        RecordingMail.Sent toAdmin = onlyEmailTo(admin);
        assertThat(toAdmin.text()).contains("Ali Eats").contains("http://localhost:3000/en/admin/deals?deal=" + dealId + "\n")
                .contains("cannot be turned off").doesNotContain("/settings");
        assertThat(emailsTo(creator)).isEmpty();
        Map<String, Object> adminNotice = notice(admin, "dispute_raised");
        assertThat(adminNotice).containsEntry("topic", "account").containsEntry("actorName", "Ali Eats");
        assertThat(target(adminNotice)).containsEntry("type", "admin_deal").containsEntry("id", dealId);
        Map<String, Object> brandNotice = notice(brand, "dispute_raised");
        assertThat(brandNotice).containsEntry("topic", "terms").containsEntry("actorName", "Ali Eats");
        assertThat(target(brandNotice)).containsEntry("type", "deal").containsEntry("id", dealId).containsEntry("tab", "terms");

        prefs(brand, "{\"terms\":false}").andExpect(status().isOk());
        mail.sent.clear();
        settle(admin, dealId, "cancel", NOTE).andExpect(status().isOk());

        RecordingMail.Sent toCreator = onlyEmailTo(creator);
        assertThat(toCreator.subject()).contains("settled");
        assertThat(toCreator.text()).contains("cancelled").contains(NOTE).contains("http://localhost:3000/en/deals/" + dealId + "\n");
        assertThat(emailsTo(brand)).isEmpty();
        assertThat(emailsTo(admin)).isEmpty();
        assertThat(notice(brand, "dispute_settled")).containsEntry("detail", "cancel").containsEntry("topic", "terms");
        assertThat(notice(creator, "dispute_settled")).containsEntry("detail", "cancel");
    }

    @Test
    @DisplayName("FR-24, FR-30: a dispute taken back is emailed to the other side and the admins")
    void takenBack() throws Exception {
        Account brand = approved("BRAND", "Zain Cafe");
        Account creator = approved("CREATOR", "Ali Eats");
        Account admin = admin("Huda Admin");
        speak(admin, "en");
        String dealId = activeDeal(brand, creator);
        raiseDispute(brand, dealId, REASON).andExpect(status().isOk());
        emailsTo(creator);
        mail.sent.clear();

        withdrawDispute(brand, dealId).andExpect(status().isOk());

        assertThat(onlyEmailTo(creator).subject()).contains("Zain Cafe").contains("took back");
        assertThat(onlyEmailTo(admin).text()).contains("Zain Cafe").contains("/en/admin/deals?deal=" + dealId);
        assertThat(emailsTo(brand)).isEmpty();
        assertThat(notice(creator, "dispute_withdrawn")).containsEntry("actorName", "Zain Cafe");
    }

    @Test
    @DisplayName("FR-09, FR-30: the brand whose campaign an admin closed is emailed with the admin's note and a link to the campaign")
    void campaignClosedByAdmin() throws Exception {
        Account brand = approved("BRAND", "Zain Cafe");
        Account admin = admin("Huda Admin");
        Spec spec = new Spec();
        spec.title = "Eid sweets box";
        String campaign = campaign(brand, spec);

        mvc.perform(post("/api/v1/admin/campaigns/" + campaign + "/close").header(HttpHeaders.AUTHORIZATION, admin.auth())
                .contentType(MediaType.APPLICATION_JSON).content("{\"note\":\"" + NOTE + "\"}")).andExpect(status().isOk());

        RecordingMail.Sent email = onlyEmailTo(brand);
        assertThat(email.subject()).contains("Eid sweets box");
        assertThat(email.text()).contains(NOTE).contains("http://localhost:3000/en/campaigns/" + campaign + "\n");
        Map<String, Object> notice = notice(brand, "campaign_closed_by_admin");
        assertThat(notice).containsEntry("detail", NOTE).containsEntry("campaignTitle", "Eid sweets box")
                .containsEntry("topic", "applications");
        assertThat(target(notice)).containsEntry("type", "campaign").containsEntry("id", campaign);
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> target(Map<String, Object> notice) {
        return (Map<String, Object>) notice.get("target");
    }
}
