package iq.wasla.notifications;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;

import com.jayway.jsonpath.JsonPath;

import iq.wasla.campaigns.CampaignRules;
import iq.wasla.deals.DealsIntegrationTest;

import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.ResultActions;

/** Real deals with notice emails switched on and kept in memory instead of sent. */
@TestPropertySource(properties = "wasla.notifications.email-enabled=true")
@Import(RecordingMail.Config.class)
abstract class NotificationsIntegrationTest extends DealsIntegrationTest {

    @Autowired
    RecordingMail mail;

    @Autowired
    NotificationReminderJob reminders;

    @Autowired
    NotificationEmails emails;

    // Other test classes leave their notices' emails waiting; only this test's own may go out.
    @BeforeEach
    void dropWaitingEmails() {
        await().atMost(Duration.ofSeconds(30)).until(emails::idle);
        asSystem("update notifications set email_state = 'NONE' where email_state in ('PENDING', 'SENDING', 'HELD')");
        asSystem("update campaigns set application_mail_window_at = null where application_mail_window_at is not null");
        mail.failing = false;
        mail.sent.clear();
    }

    /** Waits until every email the work so far caused was sent, held or dropped. */
    void settle() {
        await().atMost(Duration.ofSeconds(30)).until(() -> {
            if (!emails.idle()) {
                return false;
            }
            if (one("select count(*) from notifications where email_state = 'PENDING'", Integer.class) == 0) {
                return true;
            }
            emails.wake();
            return false;
        });
    }

    String emailOf(Account account) {
        return one("select email from users where id = ?::uuid", String.class, account.id());
    }

    List<RecordingMail.Sent> emailsTo(Account account) {
        settle();
        String address = emailOf(account);
        return mail.sent.stream().filter(sent -> sent.to().equals(address)).toList();
    }

    RecordingMail.Sent onlyEmailTo(Account account) {
        List<RecordingMail.Sent> sent = emailsTo(account);
        assertThat(sent).hasSize(1);
        return sent.getFirst();
    }

    void speak(Account account, String locale) {
        asSystem("update users set locale = ? where id = ?::uuid", locale, account.id());
    }

    ResultActions notifications(Account account, String... query) throws Exception {
        var request = get("/api/v1/me/notifications").header(HttpHeaders.AUTHORIZATION, account.auth());
        for (int i = 0; i < query.length; i += 2) {
            request.param(query[i], query[i + 1]);
        }
        return mvc.perform(request);
    }

    /** The account's notices as the API answers them, newest first. */
    List<Map<String, Object>> notices(Account account) throws Exception {
        return JsonPath.read(notifications(account, "pageSize", "100").andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(), "$.items");
    }

    List<Map<String, Object>> notices(Account account, String kind) throws Exception {
        return notices(account).stream().filter(notice -> kind.equals(notice.get("kind"))).toList();
    }

    /** The account's one notice of the kind. */
    Map<String, Object> notice(Account account, String kind) throws Exception {
        List<Map<String, Object>> found = notices(account, kind);
        assertThat(found).as("%s notices", kind).hasSize(1);
        return found.getFirst();
    }

    List<String> kinds(Account account) throws Exception {
        return notices(account).stream().map(notice -> (String) notice.get("kind")).toList();
    }

    long unread(Account account) throws Exception {
        return ((Number) JsonPath.read(mvc.perform(get("/api/v1/me/notifications/unread-count")
                .header(HttpHeaders.AUTHORIZATION, account.auth())).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(), "$.count")).longValue();
    }

    ResultActions markRead(Account account, Object id) throws Exception {
        return mvc.perform(post("/api/v1/me/notifications/" + id + "/read").header(HttpHeaders.AUTHORIZATION, account.auth()));
    }

    ResultActions prefs(Account account, String body) throws Exception {
        return mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put("/api/v1/me/notification-prefs")
                .header(HttpHeaders.AUTHORIZATION, account.auth()).contentType(MediaType.APPLICATION_JSON).content(body));
    }

    String invited(Account brand, String campaignId, Account creator) throws Exception {
        return JsonPath.read(mvc.perform(post("/api/v1/me/campaigns/" + campaignId + "/invitations")
                        .header(HttpHeaders.AUTHORIZATION, brand.auth()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"creatorId\":\"" + creatorProfileId(creator) + "\"}"))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.id");
    }

    ResultActions answer(Account creator, String applicationId, String move, String body) throws Exception {
        var request = post("/api/v1/me/applications/" + applicationId + "/" + move).header(HttpHeaders.AUTHORIZATION, creator.auth());
        return mvc.perform(body == null ? request : request.contentType(MediaType.APPLICATION_JSON).content(body));
    }

    static Clock baghdad(LocalDate day, String time) {
        return Clock.fixed(day.atTime(LocalTime.parse(time)).atZone(CampaignRules.BAGHDAD).toInstant(), ZoneOffset.UTC);
    }

    static Map<String, Object> target(String type, String id, String tab) {
        Map<String, Object> target = new java.util.HashMap<>();
        target.put("type", type);
        target.put("id", id);
        target.put("tab", tab);
        return target;
    }
}
