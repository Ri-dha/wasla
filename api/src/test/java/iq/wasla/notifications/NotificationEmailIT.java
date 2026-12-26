package iq.wasla.notifications;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpHeaders;

/** FR-30: the email of each notice, in the reader's language, and when none is sent (THE-22 N-03). */
class NotificationEmailIT extends NotificationsIntegrationTest {

    private static final Map<String, String> GREETING = Map.of("en", "Hi Zain Cafe,", "ar", "مرحباً Zain Cafe،", "ckb", "سڵاو Zain Cafe،");

    private static Account reader;
    private static Account other;
    private static String dealId;
    private static String campaignId;

    static Stream<Arguments> kindsAndLanguages() {
        return Arrays.stream(NotificationKind.values())
                .filter(kind -> kind != NotificationKind.ACCOUNT_APPROVED && kind != NotificationKind.ACCOUNT_REJECTED)
                .flatMap(kind -> Stream.of("en", "ar", "ckb").map(locale -> Arguments.of(kind, locale)));
    }

    @ParameterizedTest(name = "{0} in {1}")
    @MethodSource("kindsAndLanguages")
    @DisplayName("FR-30: every kind renders in English, Arabic and Kurdish with its facts, a link to its page and where to turn it off")
    void rendersEveryKind(NotificationKind kind, String locale) throws Exception {
        readerAndDeal();
        speak(reader, locale);
        asSystem("update notifications set read_at = now() where user_id = ?::uuid and read_at is null", reader.id());
        asSystem("""
                insert into notifications (user_id, kind, params, campaign_id, deal_id)
                values (?::uuid, ?, '{"actorName":"Ali Eats","campaignTitle":"Eid sweets box","amount":125000,"count":2,
                                      "detail":"2027-03-09","markedAt":"2027-03-01T09:00:00+00:00"}'::jsonb, ?::uuid, ?::uuid)
                """, reader.id(), kind.json(), campaignId, dealId);

        emails.dispatch(Clock.systemUTC());

        RecordingMail.Sent email = onlyEmailTo(reader);
        String site = "http://localhost:3000/" + locale;
        String page = site + NotificationLinks.path(NotificationLinks.target(kind,
                java.util.UUID.fromString(campaignId), java.util.UUID.fromString(dealId)));
        assertThat(email.subject()).isNotBlank().doesNotContain("{").doesNotContain("email.notice");
        assertThat(email.text()).contains(GREETING.get(locale)).contains(page + "\n").doesNotContain("{").doesNotContain("null");
        assertThat(email.html()).contains("href=\"" + page + "\"").contains(locale.equals("en") ? "dir=\"ltr\"" : "dir=\"rtl\"");
        if (kind.topic() == NotificationTopic.ACCOUNT) {
            assertThat(email.text()).doesNotContain("/settings");
        } else {
            assertThat(email.text()).contains(site + "/settings#email-notices").contains("Eid sweets box");
        }
        if (!locale.equals("en")) {
            assertThat(email.subject() + email.text()).matches("(?s).*\\p{IsArabic}.*");
        }
        switch (kind) {
            case PAYMENT_MARKED_PAID -> assertThat(email.text()).contains("125,000 IQD").contains("2027-03-15").contains("Ali Eats");
            case PAYMENT_CONFIRM_SOON, PAYMENT_OVERDUE, PAYMENT_DUE_SOON -> assertThat(email.text()).contains("125,000 IQD").contains("2027-03-09");
            case TERMS_CHANGED, DELIVERABLE_SUBMITTED -> assertThat(email.text()).contains("Ali Eats").contains("2027-03-09");
            case MESSAGE_RECEIVED -> assertThat(email.text()).contains("Ali Eats").contains("2027-03-09");
            default -> {
            }
        }
        assertThat(one("select email_state from notifications where user_id = ?::uuid and kind = ? order by created_at desc limit 1",
                String.class, reader.id(), kind.json())).isEqualTo("SENT");
    }

    @ParameterizedTest
    @ValueSource(strings = {"en", "ar", "ckb"})
    @DisplayName("FR-30: the email goes out in the reader's saved language, not the actor's")
    void usesTheReadersLanguage(String locale) throws Exception {
        Account brand = approved("BRAND", "Zain Cafe");
        Account creator = approved("CREATOR", "Ali Eats");
        speak(brand, locale);
        String campaign = campaign(brand, new Spec());

        applied(creator, campaign);

        RecordingMail.Sent email = onlyEmailTo(brand);
        assertThat(email.subject()).isEqualTo(Map.of("en", "New application to Eid sweets box",
                "ar", "طلب جديد على حملة Eid sweets box", "ckb", "داواکارییەکی نوێ بۆ کەمپەینی Eid sweets box").get(locale));
        assertThat(email.text()).contains("Ali Eats").contains("http://localhost:3000/" + locale + "/campaigns/" + campaign)
                .doesNotContain(emailOf(creator));
    }

    @Test
    @DisplayName("FR-30: a topic turned off sends no email and still writes the in-app notice; the other topics still email")
    void topicTurnedOff() throws Exception {
        Account brand = approved("BRAND", "Zain Cafe");
        Account creator = approved("CREATOR", "Ali Eats");
        prefs(brand, "{\"applications\":false}").andExpect(status().isOk());
        String campaign = campaign(brand, new Spec());

        String dealId = dealBetween(brand, creator, campaign, 250_000);
        assertThat(emailsTo(brand)).isEmpty();
        assertThat(kinds(brand)).containsExactly("application_received");
        assertThat(one("select email_state from notifications where user_id = ?::uuid", String.class, brand.id())).isEqualTo("OFF");
        assertThat(one("select application_mail_window_at is null from campaigns where id = ?::uuid", Boolean.class, campaign)).isTrue();
        assertThat(onlyEmailTo(creator).subject()).isEqualTo("Your application to Eid sweets box was accepted");

        accept(creator, dealId, 1).andExpect(status().isOk());
        assertThat(onlyEmailTo(brand).subject()).isEqualTo("Ali Eats accepted the terms for Eid sweets box");
    }

    @Test
    @DisplayName("FR-30, FR-02: account emails ignore the switches, and the notice of a decision sends no second email")
    void accountEmailsIgnorePrefs() throws Exception {
        Account newcomer = signUp("BRAND", "Dijla Books");
        prefs(newcomer, "{\"applications\":false,\"terms\":false,\"deliverables\":false,\"payments\":false,\"messages\":false}")
                .andExpect(status().isOk());
        String admin = adminAuth();
        String adminId = one("select id::text from users where role = 'ADMIN' order by created_at desc limit 1", String.class);
        prefs(new Account(adminId, admin), "{\"applications\":false,\"terms\":false,\"deliverables\":false,\"payments\":false,\"messages\":false}")
                .andExpect(status().isOk());
        mail.sent.clear();

        mvc.perform(post("/api/v1/admin/users/" + newcomer.id() + "/document/approve").header(HttpHeaders.AUTHORIZATION, admin))
                .andExpect(status().isOk());

        verify(mailer).sendDocumentApproved(argThat(user -> user.getId().toString().equals(newcomer.id())), any());
        assertThat(emailsTo(newcomer)).isEmpty();
        assertThat(one("select email_state from notifications where user_id = ?::uuid and kind = 'account_approved'",
                String.class, newcomer.id())).isEqualTo("NONE");

        signUp("CREATOR", "Sara Travels");
        settle();
        String adminEmail = one("select email from users where id = ?::uuid", String.class, adminId);
        assertThat(mail.sent).filteredOn(sent -> sent.to().equals(adminEmail)).singleElement()
                .satisfies(sent -> assertThat(sent.text()).contains("Sara Travels").contains("http://localhost:3000/ar/admin/users"));
    }

    @Test
    @DisplayName("FR-30: a failing mail provider does not fail the action; the notice is written and its email goes out later, once")
    void aFailingSenderDoesNotFailTheAction() throws Exception {
        Account brand = approved("BRAND", "Zain Cafe");
        Account creator = approved("CREATOR", "Ali Eats");
        String dealId = dealBetween(brand, creator);
        emailsTo(creator);
        mail.sent.clear();
        mail.failing = true;

        cancel(brand, dealId).andExpect(status().isOk());

        assertThat(emailsTo(creator)).isEmpty();
        assertThat(notices(creator, "deal_cancelled")).hasSize(1);
        assertThat(dealState(dealId)).isEqualTo("CANCELLED");
        String state = "select email_state || ' ' || email_attempts from notifications where user_id = ?::uuid and kind = 'deal_cancelled'";
        assertThat(one(state, String.class, creator.id())).isEqualTo("SENDING 1");

        mail.failing = false;
        Instant now = Instant.now();
        emails.dispatch(Clock.fixed(now.plus(Duration.ofMinutes(1)), ZoneOffset.UTC));
        assertThat(emailsTo(creator)).isEmpty();
        reminders.remind(Clock.fixed(now.plus(Duration.ofMinutes(6)), ZoneOffset.UTC));
        reminders.remind(Clock.fixed(now.plus(Duration.ofMinutes(12)), ZoneOffset.UTC));

        assertThat(onlyEmailTo(creator).subject()).isEqualTo("The deal for Eid sweets box was cancelled");
        assertThat(one(state, String.class, creator.id())).isEqualTo("SENT 2");
    }

    @Test
    @DisplayName("FR-30: an email that fails three times is given up, and a suspended reader is sent none")
    void givesUpAndSkipsSuspended() throws Exception {
        Account brand = approved("BRAND", "Zain Cafe");
        Account creator = approved("CREATOR", "Ali Eats");
        String dealId = dealBetween(brand, creator);
        emailsTo(brand);
        mail.sent.clear();
        mail.failing = true;

        cancel(brand, dealId).andExpect(status().isOk());
        emailsTo(creator);
        Instant now = Instant.now();
        for (int minutes : List.of(6, 12, 18, 24)) {
            emails.dispatch(Clock.fixed(now.plus(Duration.ofMinutes(minutes)), ZoneOffset.UTC));
        }
        assertThat(one("select email_state || ' ' || email_attempts from notifications where user_id = ?::uuid and kind = 'deal_cancelled'",
                String.class, creator.id())).isEqualTo("FAILED 3");

        mail.failing = false;
        asSystem("update users set status = 'SUSPENDED' where id = ?::uuid", brand.id());
        asSystem("insert into notifications (user_id, kind) values (?::uuid, 'deal_completed')", brand.id());
        emails.dispatch(Clock.systemUTC());
        assertThat(emailsTo(brand)).isEmpty();
        assertThat(one("select email_state from notifications where user_id = ?::uuid and kind = 'deal_completed'",
                String.class, brand.id())).isEqualTo("NONE");
    }

    private void readerAndDeal() throws Exception {
        if (reader == null) {
            reader = approved("BRAND", "Zain Cafe");
            other = approved("CREATOR", "Ali Eats");
            campaignId = campaign(reader, new Spec());
            dealId = dealBetween(reader, other, campaignId, 250_000);
        }
        await().atMost(Duration.ofSeconds(30)).until(emails::idle);
        asSystem("update notifications set email_state = 'NONE' where email_state in ('PENDING', 'SENDING', 'HELD')");
        asSystem("update campaigns set application_mail_window_at = null where application_mail_window_at is not null");
        mail.sent.clear();
    }
}
