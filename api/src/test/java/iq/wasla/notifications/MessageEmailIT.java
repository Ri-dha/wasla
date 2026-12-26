package iq.wasla.notifications;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** FR-30, FR-23: a thread emails its reader once until they open it (THE-22 N-03). */
class MessageEmailIT extends NotificationsIntegrationTest {

    @Test
    @DisplayName("FR-30: the first unread message emails the other side, the next ones do not, and after the thread is opened the next message emails again")
    void oneEmailPerQuietThread() throws Exception {
        Account brand = approved("BRAND", "Zain Cafe");
        Account creator = approved("CREATOR", "Ali Eats");
        String dealId = dealBetween(brand, creator);
        emailsTo(brand);
        mail.sent.clear();

        sent(creator, dealId, "Can we do 300?");
        RecordingMail.Sent first = onlyEmailTo(brand);
        assertThat(first.subject()).isEqualTo("New message from Ali Eats");
        assertThat(first.text()).contains("Can we do 300?").contains("http://localhost:3000/en/deals/" + dealId + "/messages")
                .contains("http://localhost:3000/en/settings#email-notices");

        sent(creator, dealId, "Or 280?");
        sent(creator, dealId, "Let me know");
        assertThat(emailsTo(brand)).hasSize(1);
        assertThat(notice(brand, "message_received")).containsEntry("count", 3).containsEntry("detail", "Let me know");
        assertThat(emailsTo(creator)).isEmpty();

        messages(brand, dealId).andExpect(status().isOk());
        sent(creator, dealId, "Hello again");
        List<RecordingMail.Sent> toBrand = emailsTo(brand);
        assertThat(toBrand).hasSize(2);
        assertThat(toBrand.get(1).text()).contains("Hello again").doesNotContain("Let me know");
        assertThat(notices(brand, "message_received")).hasSize(2);
    }

    @Test
    @DisplayName("FR-30: marking the notice read in the bell also lets the next message email; a reply emails the first writer")
    void readInTheBellCountsAsRead() throws Exception {
        Account brand = approved("BRAND", "Zain Cafe");
        Account creator = approved("CREATOR", "Ali Eats");
        String dealId = dealBetween(brand, creator);
        emailsTo(brand);
        mail.sent.clear();

        sent(creator, dealId, "First");
        markRead(brand, notice(brand, "message_received").get("id")).andExpect(status().isNoContent());
        sent(creator, dealId, "Second");
        assertThat(emailsTo(brand)).hasSize(2);

        sent(brand, dealId, "Reply");
        assertThat(onlyEmailTo(creator).subject()).isEqualTo("New message from Zain Cafe");
    }

    @Test
    @DisplayName("FR-30, NFR-04: the email quotes at most 140 characters of the message and names no file or address")
    void quotesOnlyAnExcerpt() throws Exception {
        Account brand = approved("BRAND", "Zain Cafe");
        Account creator = approved("CREATOR", "Ali Eats");
        String dealId = dealBetween(brand, creator);
        emailsTo(brand);
        mail.sent.clear();
        String file = uploaded(creator, "MESSAGE_ATTACHMENT");

        sent(creator, dealId, "a".repeat(140) + "SECRET-TAIL", file);

        RecordingMail.Sent email = onlyEmailTo(brand);
        assertThat(email.text()).contains("a".repeat(140)).doesNotContain("SECRET-TAIL").doesNotContain(file)
                .doesNotContain("shot.png").doesNotContain(emailOf(creator));
        assertThat(email.html()).doesNotContain("SECRET-TAIL").doesNotContain(file).doesNotContain(emailOf(creator));
    }

    @Test
    @DisplayName("FR-30: with message emails turned off, a message still shows in the bell and sends nothing")
    void turnedOff() throws Exception {
        Account brand = approved("BRAND", "Zain Cafe");
        Account creator = approved("CREATOR", "Ali Eats");
        String dealId = dealBetween(brand, creator);
        prefs(brand, "{\"messages\":false}").andExpect(status().isOk());
        emailsTo(brand);
        mail.sent.clear();

        sent(creator, dealId, "Hello");

        assertThat(emailsTo(brand)).isEmpty();
        assertThat(notice(brand, "message_received")).containsEntry("count", 1);
        assertThat(one("select email_state from notifications where user_id = ?::uuid and kind = 'message_received'",
                String.class, brand.id())).isEqualTo("OFF");
    }
}
