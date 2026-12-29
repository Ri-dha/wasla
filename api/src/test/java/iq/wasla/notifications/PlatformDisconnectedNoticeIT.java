package iq.wasla.notifications;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Clock;
import java.util.Map;
import java.util.UUID;

import com.jayway.jsonpath.JsonPath;

import iq.wasla.campaigns.TestClock;
import iq.wasla.stats.FakePlatformAdapter;
import iq.wasla.stats.StatsSyncJob;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;

/** FR-29, FR-30: the notice and the email of an account a platform disconnected (THE-24 ST-04). */
class PlatformDisconnectedNoticeIT extends NotificationsIntegrationTest {

    @Autowired
    StatsSyncJob job;

    @Autowired
    Clock clock;

    @BeforeEach
    @AfterEach
    void removeConnectedAccounts() {
        asSystem("delete from social_accounts");
    }

    /** Connects an account whose token the fake platform refuses at the next sync, then runs that sync a day later. */
    private void loseConnection(Account creator, String platform) throws Exception {
        TestClock.setBaghdad("2027-03-01T10:00:00");
        String url = JsonPath.read(mvc.perform(post("/api/v1/me/social-accounts/" + platform + "/connect")
                        .header(HttpHeaders.AUTHORIZATION, creator.auth()))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(), "$.authorizeUrl");
        String code = FakePlatformAdapter.codeFor("revoked-" + UUID.randomUUID().toString().substring(0, 8));
        mvc.perform(post("/api/v1/social/callback/" + platform).header(HttpHeaders.AUTHORIZATION, creator.auth())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\"%s\",\"state\":\"%s\"}".formatted(code, url.substring(url.indexOf("state=") + 6))))
                .andExpect(status().isOk());
        mail.sent.clear();
        TestClock.setBaghdad("2027-03-02T03:30:00");
        assertThat(job.sync(clock).disconnected()).isOne();
    }

    @Test
    @DisplayName("FR-29, FR-30: a creator whose token was refused gets a notice that opens the profile and an email with the platform's name")
    void noticeAndEmail() throws Exception {
        Account creator = approved("CREATOR", "Rami Revoked");

        loseConnection(creator, "instagram");

        Map<String, Object> notice = notice(creator, "platform_disconnected");
        assertThat(notice).containsEntry("topic", "account").containsEntry("detail", "instagram");
        assertThat(target(notice)).containsEntry("type", "profile");
        RecordingMail.Sent email = onlyEmailTo(creator);
        assertThat(email.subject()).isEqualTo("Your Instagram account was disconnected from Wasla");
        assertThat(email.text()).contains("Instagram no longer lets Wasla read your account")
                .contains("http://localhost:3000/en/profile").contains("It cannot be turned off")
                .doesNotContain("admin").doesNotContain("/settings").doesNotContain("fake-");
        assertThat(email.html()).contains("Reconnect Instagram");
    }

    @Test
    @DisplayName("FR-30: the email follows no switch: a creator who turned every email topic off is still told")
    void alwaysEmailed() throws Exception {
        Account creator = approved("CREATOR", "Rami Revoked");
        prefs(creator, "{\"applications\":false,\"terms\":false,\"deliverables\":false,\"payments\":false,\"messages\":false}")
                .andExpect(status().isOk());

        loseConnection(creator, "tiktok");

        assertThat(onlyEmailTo(creator).subject()).contains("TikTok");
    }

    @Test
    @DisplayName("FR-30: the email is in the creator's language, Arabic and Kurdish too")
    void inTheCreatorsLanguage() throws Exception {
        Account arabic = approved("CREATOR", "Rami Revoked");
        speak(arabic, "ar");
        loseConnection(arabic, "instagram");
        RecordingMail.Sent toArabic = onlyEmailTo(arabic);
        assertThat(toArabic.subject()).isEqualTo("انقطع ربط حسابك على Instagram بوصلة");
        assertThat(toArabic.text()).contains("http://localhost:3000/ar/profile").contains("إعادة ربط Instagram");

        asSystem("delete from social_accounts");
        Account kurdish = approved("CREATOR", "Karwan Revoked");
        speak(kurdish, "ckb");
        loseConnection(kurdish, "instagram");
        RecordingMail.Sent toKurdish = onlyEmailTo(kurdish);
        assertThat(toKurdish.subject()).contains("Instagram").contains("وەسڵە");
        assertThat(toKurdish.text()).contains("http://localhost:3000/ckb/profile");
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> target(Map<String, Object> notice) {
        return (Map<String, Object>) notice.get("target");
    }
}
