package iq.wasla.notifications;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** FR-27, FR-30, PRD P3: the reminder job, by a fixed clock (THE-22 PY-03). */
class ReminderJobIT extends NotificationsIntegrationTest {

    Account brand;
    Account creator;

    @BeforeEach
    void accounts() throws Exception {
        brand = approved("BRAND", "Zain Cafe");
        creator = approved("CREATOR", "Ali Eats");
    }

    /** An active deal whose first payment of 150,000 is due in 3 days and whose second in 27. */
    private String dealDueInThreeDays(Account withCreator) throws Exception {
        String dealId = dealBetween(brand, withCreator);
        edit(brand, dealId, terms(300_000)).andExpect(status().isCreated());
        accept(withCreator, dealId, 2).andExpect(status().isOk()).andExpect(jsonPath("$.deal.state").value("active"));
        emailsTo(brand);
        mail.sent.clear();
        return dealId;
    }

    @Test
    @DisplayName("FR-27: the day after a payment's due date both sides are told it is overdue, by notice and email, once")
    void overdueTheDayAfter() throws Exception {
        String dealId = dealDueInThreeDays(creator);
        String first = payment(dealId, 1);
        LocalDate due = TODAY.plusDays(3);
        asSystem("update payments set due_reminded_at = now() where deal_id = ?::uuid", dealId);

        reminders.remind(baghdad(due, "23:50"));
        assertThat(notices(brand, "payment_overdue")).isEmpty();
        assertThat(notices(creator, "payment_overdue")).isEmpty();

        reminders.remind(baghdad(due.plusDays(1), "00:10"));
        assertThat(notice(brand, "payment_overdue")).containsEntry("topic", "payments").containsEntry("actorName", "Ali Eats")
                .containsEntry("amount", 150_000).containsEntry("detail", due.toString()).containsEntry("paymentId", first)
                .containsEntry("dealId", dealId).containsEntry("target", target("payments", null, null));
        assertThat(notice(creator, "payment_overdue")).containsEntry("actorName", "Zain Cafe").containsEntry("amount", 150_000)
                .containsEntry("detail", due.toString());
        assertThat(onlyEmailTo(brand).text()).contains("150,000 IQD").contains(due.toString()).contains("http://localhost:3000/en/payments");
        assertThat(onlyEmailTo(creator).subject()).isEqualTo("A payment for Eid sweets box is overdue");

        reminders.remind(baghdad(due.plusDays(1), "00:25"));
        reminders.remind(baghdad(due.plusDays(2), "09:00"));
        assertThat(notices(brand, "payment_overdue")).hasSize(1);
        assertThat(notices(creator, "payment_overdue")).hasSize(1);
        assertThat(emailsTo(brand)).hasSize(1);
        assertThat(emailsTo(creator)).hasSize(1);
    }

    @Test
    @DisplayName("FR-27: no overdue notice for a payment already marked paid or confirmed, nor on a deal that is cancelled, completed or disputed")
    void overdueLeavesTheRestAlone() throws Exception {
        String marked = dealDueInThreeDays(creator);
        markPaid(brand, payment(marked, 1)).andExpect(status().isOk());
        Account second = approved("CREATOR", "Sara Travels");
        String confirmed = dealDueInThreeDays(second);
        pay(brand, second, payment(confirmed, 1));
        Account third = approved("CREATOR", "Omar Cooks");
        String disputed = dealDueInThreeDays(third);
        asSystem("update deals set state = 'DISPUTED' where id = ?::uuid", disputed);
        Account fourth = approved("CREATOR", "Lana Beauty");
        String completed = dealDueInThreeDays(fourth);
        asSystem("update deals set state = 'COMPLETED', completed_at = now() where id = ?::uuid", completed);
        Account fifth = approved("CREATOR", "Noor Fit");
        String cancelled = dealDueInThreeDays(fifth);
        asSystem("update deals set state = 'CANCELLED', cancelled_at = now() where id = ?::uuid", cancelled);

        reminders.remind(baghdad(TODAY.plusDays(4), "00:10"));

        assertThat(notices(brand, "payment_overdue")).isEmpty();
        for (Account side : List.of(creator, second, third, fourth, fifth)) {
            assertThat(notices(side, "payment_overdue")).isEmpty();
        }
        asSystem("update deals set state = 'ACTIVE' where id = ?::uuid", disputed);
    }

    @Test
    @DisplayName("FR-30: three days before a payment's due date the brand alone is reminded, once, and not when it is already marked paid")
    void dueSoonThreeDaysBefore() throws Exception {
        String dealId = dealBetween(brand, creator);
        LocalDate due = TODAY.plusDays(10);
        long half = 150_000;
        edit(brand, dealId, """
                {"deliverables":[{"title":"Unboxing reel","type":"reel","platform":"instagram","dueDate":"%s"}],
                 "price":300000,"revisions":1,"usageRights":"paid_ads_3m",
                 "payments":[{"trigger":"on_start","amount":%d,"dueDate":"%s"},{"trigger":"after_approval","amount":%d,"dueDate":"%s"}]}
                """.formatted(TODAY.plusDays(20), half, due, half, due)).andExpect(status().isCreated());
        accept(creator, dealId, 2).andExpect(status().isOk()).andExpect(jsonPath("$.deal.state").value("active"));
        String first = payment(dealId, 1);
        markPaid(brand, payment(dealId, 2)).andExpect(status().isOk());
        emailsTo(brand);
        mail.sent.clear();

        reminders.remind(baghdad(due.minusDays(4), "23:50"));
        assertThat(notices(brand, "payment_due_soon")).isEmpty();

        reminders.remind(baghdad(due.minusDays(3), "00:10"));
        assertThat(notice(brand, "payment_due_soon")).containsEntry("topic", "payments").containsEntry("actorName", "Ali Eats")
                .containsEntry("amount", 150_000).containsEntry("detail", due.toString()).containsEntry("paymentId", first)
                .containsEntry("target", target("deal", dealId, "work"));
        assertThat(notices(creator, "payment_due_soon")).isEmpty();
        assertThat(onlyEmailTo(brand).text()).contains("150,000 IQD").contains("Ali Eats").contains(due.toString())
                .contains("http://localhost:3000/en/deals/" + dealId + "/work");
        assertThat(emailsTo(creator)).isEmpty();

        reminders.remind(baghdad(due.minusDays(3), "00:25"));
        reminders.remind(baghdad(due.minusDays(1), "09:00"));
        assertThat(notices(brand, "payment_due_soon")).hasSize(1);
        assertThat(emailsTo(brand)).hasSize(1);
    }

    @Test
    @DisplayName("FR-26, FR-30: three days before a marked payment confirms itself the creator alone is reminded, once; a payment marked again is reminded again")
    void confirmSoonThreeDaysBefore() throws Exception {
        String dealId = dealDueInThreeDays(creator);
        String first = payment(dealId, 1);
        markPaid(brand, first).andExpect(status().isOk());
        emailsTo(creator);
        mail.sent.clear();
        asSystem("update payments set due_reminded_at = now(), overdue_notified_at = now() where deal_id = ?::uuid", dealId);
        LocalDate confirms = TODAY.plusDays(14);

        reminders.remind(baghdad(confirms.minusDays(4), "23:50"));
        assertThat(notices(creator, "payment_confirm_soon")).isEmpty();

        reminders.remind(baghdad(confirms.minusDays(3), "00:10"));
        assertThat(notice(creator, "payment_confirm_soon")).containsEntry("topic", "payments").containsEntry("actorName", "Zain Cafe")
                .containsEntry("amount", 150_000).containsEntry("detail", confirms.toString()).containsEntry("paymentId", first)
                .containsEntry("target", target("deal", dealId, "work"));
        assertThat(notices(brand, "payment_confirm_soon")).isEmpty();
        assertThat(onlyEmailTo(creator).text()).contains("150,000 IQD").contains(confirms.toString());
        assertThat(emailsTo(brand)).isEmpty();

        reminders.remind(baghdad(confirms.minusDays(3), "00:25"));
        reminders.remind(baghdad(confirms.minusDays(1), "09:00"));
        assertThat(notices(creator, "payment_confirm_soon")).hasSize(1);
        assertThat(emailsTo(creator)).hasSize(1);

        unmark(brand, first).andExpect(status().isOk());
        markPaid(brand, first).andExpect(status().isOk());
        reminders.remind(baghdad(confirms.minusDays(1), "09:30"));
        reminders.remind(baghdad(confirms.minusDays(1), "09:45"));
        assertThat(notices(creator, "payment_confirm_soon")).hasSize(2);
    }

    @Test
    @DisplayName("FR-30: no confirm reminder after the creator confirmed the payment or reported it as not received")
    void confirmSoonLeavesTheRestAlone() throws Exception {
        String dealId = dealDueInThreeDays(creator);
        pay(brand, creator, payment(dealId, 1));
        markPaid(brand, payment(dealId, 2)).andExpect(status().isOk());
        notReceived(creator, payment(dealId, 2), "Nothing arrived").andExpect(status().isOk());

        reminders.remind(baghdad(TODAY.plusDays(11), "00:10"));
        reminders.remind(baghdad(TODAY.plusDays(13), "00:10"));

        assertThat(notices(creator, "payment_confirm_soon")).isEmpty();
    }

    @Test
    @DisplayName("FR-30: the first application emails the brand at once; those of the next hour wait and are sent as one email with their count, and each still has its own notice")
    void groupedApplicationEmail() throws Exception {
        String campaign = campaign(brand, new Spec());
        Instant start = Instant.now();

        applied(creator, campaign);
        assertThat(onlyEmailTo(brand).subject()).isEqualTo("New application to Eid sweets box");

        applied(approved("CREATOR", "Sara Travels"), campaign);
        applied(approved("CREATOR", "Omar Cooks"), campaign);
        assertThat(emailsTo(brand)).hasSize(1);
        assertThat(notices(brand, "application_received")).hasSize(3);

        reminders.remind(Clock.fixed(start.plus(Duration.ofMinutes(45)), ZoneOffset.UTC));
        assertThat(emailsTo(brand)).hasSize(1);

        Instant hourEnd = Instant.now().plus(Duration.ofMinutes(61));
        reminders.remind(Clock.fixed(hourEnd, ZoneOffset.UTC));
        List<RecordingMail.Sent> toBrand = emailsTo(brand);
        assertThat(toBrand).hasSize(2);
        assertThat(toBrand.get(1).subject()).isEqualTo("2 new applications to Eid sweets box");
        assertThat(toBrand.get(1).text()).contains("http://localhost:3000/en/campaigns/" + campaign)
                .contains("http://localhost:3000/en/settings#email-notices");
        assertThat(one("select count(*) from notifications where campaign_id = ?::uuid and email_state = 'SENT'", Integer.class, campaign))
                .isEqualTo(3);

        reminders.remind(Clock.fixed(hourEnd.plus(Duration.ofMinutes(15)), ZoneOffset.UTC));
        reminders.remind(Clock.fixed(hourEnd.plus(Duration.ofMinutes(75)), ZoneOffset.UTC));
        assertThat(emailsTo(brand)).hasSize(2);
        assertThat(notices(brand, "application_received")).hasSize(3);
    }

    @Test
    @DisplayName("FR-30: a single application sends only the immediate email, and the next one after the hour is immediate again")
    void aSingleApplication() throws Exception {
        String campaign = campaign(brand, new Spec());

        applied(creator, campaign);
        assertThat(emailsTo(brand)).hasSize(1);

        Instant later = Instant.now().plus(Duration.ofMinutes(61));
        reminders.remind(Clock.fixed(later, ZoneOffset.UTC));
        reminders.remind(Clock.fixed(later.plus(Duration.ofMinutes(15)), ZoneOffset.UTC));
        assertThat(emailsTo(brand)).hasSize(1);
        assertThat(one("select application_mail_window_at is null from campaigns where id = ?::uuid", Boolean.class, campaign)).isTrue();

        applied(approved("CREATOR", "Sara Travels"), campaign);
        List<RecordingMail.Sent> toBrand = emailsTo(brand);
        assertThat(toBrand).hasSize(2);
        assertThat(toBrand.get(1).subject()).isEqualTo("New application to Eid sweets box");
        assertThat(toBrand.get(1).text()).contains("Sara Travels");
    }

    @Test
    @DisplayName("FR-30: one application held in the hour is sent as its own email; with application emails turned off meanwhile, nothing is sent")
    void oneHeldAndTurnedOff() throws Exception {
        String campaign = campaign(brand, new Spec());
        applied(creator, campaign);
        applied(approved("CREATOR", "Sara Travels"), campaign);
        assertThat(emailsTo(brand)).hasSize(1);

        Instant hourEnd = Instant.now().plus(Duration.ofMinutes(61));
        reminders.remind(Clock.fixed(hourEnd, ZoneOffset.UTC));
        List<RecordingMail.Sent> toBrand = emailsTo(brand);
        assertThat(toBrand).hasSize(2);
        assertThat(toBrand.get(1).subject()).isEqualTo("New application to Eid sweets box");
        assertThat(toBrand.get(1).text()).contains("Sara Travels");

        applied(approved("CREATOR", "Omar Cooks"), campaign);
        settle();
        assertThat(one("select count(*) from notifications where campaign_id = ?::uuid and email_state = 'HELD'", Integer.class, campaign)).isOne();
        prefs(brand, "{\"applications\":false}").andExpect(status().isOk());
        reminders.remind(Clock.fixed(hourEnd.plus(Duration.ofMinutes(61)), ZoneOffset.UTC));
        assertThat(emailsTo(brand)).hasSize(2);
        assertThat(one("select count(*) from notifications where campaign_id = ?::uuid and email_state = 'OFF'", Integer.class, campaign)).isOne();
        assertThat(notices(brand, "application_received")).hasSize(3);
    }

    @Test
    @DisplayName("FR-30: of two applications claimed in one run, the earlier is emailed at once and the later is held")
    void earlierApplicationOpensTheWindow() throws Exception {
        String campaign = campaign(brand, new Spec());
        applied(creator, campaign);
        applied(approved("CREATOR", "Sara Travels"), campaign);
        settle();
        asSystem("update campaigns set application_mail_window_at = null where id = ?::uuid", campaign);
        asSystem("""
                update notifications set email_state = 'PENDING', email_attempts = 0, email_sent_at = null
                where campaign_id = ?::uuid and params->>'actorName' = 'Sara Travels'
                """, campaign);
        asSystem("""
                update notifications set email_state = 'PENDING', email_attempts = 0, email_sent_at = null
                where campaign_id = ?::uuid and params->>'actorName' = 'Ali Eats'
                """, campaign);
        mail.sent.clear();

        emails.dispatch(Clock.systemUTC());

        assertThat(onlyEmailTo(brand).text()).contains("Ali Eats");
        assertThat(one("""
                select params->>'actorName' from notifications where campaign_id = ?::uuid and email_state = 'HELD'
                """, String.class, campaign)).isEqualTo("Sara Travels");
    }

    @Test
    @DisplayName("FR-30: an email nobody sent after its notice was written is sent by the next run, once")
    void sweepsWaitingEmails() throws Exception {
        asSystem("insert into notifications (user_id, kind, params) values (?::uuid, 'deal_completed', '{\"campaignTitle\":\"Eid sweets box\"}'::jsonb)",
                brand.id());
        asSystem("""
                insert into notifications (user_id, kind, params, email_state, email_attempts, email_attempt_at)
                values (?::uuid, 'deal_cancelled', '{"campaignTitle":"Eid sweets box"}'::jsonb, 'SENDING', 1, now())
                """, creator.id());
        Instant now = Instant.now();

        reminders.remind(Clock.fixed(now.plus(Duration.ofMinutes(2)), ZoneOffset.UTC));
        assertThat(onlyEmailTo(brand).subject()).isEqualTo("The deal for Eid sweets box is complete");
        assertThat(emailsTo(creator)).isEmpty();

        reminders.remind(Clock.fixed(now.plus(Duration.ofMinutes(17)), ZoneOffset.UTC));
        reminders.remind(Clock.fixed(now.plus(Duration.ofMinutes(32)), ZoneOffset.UTC));
        assertThat(emailsTo(brand)).hasSize(1);
        assertThat(onlyEmailTo(creator).subject()).isEqualTo("The deal for Eid sweets box was cancelled");
        assertThat(one("select count(*) from notifications where user_id in (?::uuid, ?::uuid) and email_state = 'SENT' and email_sent_at is not null",
                Integer.class, brand.id(), creator.id())).isEqualTo(2);
    }

    @Test
    @DisplayName("PY-03: a run as the timer makes it takes its own lock row")
    void scheduledRunTakesTheLock() {
        reminders.run();

        assertThat(one("select count(*) from shedlock where name = 'notification-reminders' and lock_until > now()", Integer.class)).isOne();
    }
}
