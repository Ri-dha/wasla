package iq.wasla.deals;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneOffset;

import iq.wasla.campaigns.CampaignRules;
import iq.wasla.common.audit.AuditLog;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** FR-26, FR-22: the daily job that confirms a payment left at marked paid for 14 days (THE-20). */
class PaymentAutoConfirmIT extends DealsIntegrationTest {

    @Autowired
    PaymentAutoConfirmJob job;

    @Test
    @DisplayName("FR-26: a payment marked on day D is still marked at 23:59 on day D+13 in Baghdad and confirmed at 00:05 on day D+14, audited as automatic with no actor")
    void confirmsOnDayFourteen() throws Exception {
        Account brand = approved("BRAND", "Zain Cafe");
        Account creator = approved("CREATOR", "Ali Eats");
        String dealId = activeDeal(brand, creator);
        String id = payment(dealId, 1);
        markPaid(brand, id).andExpect(status().isOk());
        LocalDate marked = markedOn(id);
        deal(creator, dealId).andExpect(jsonPath("$.payments[0].autoConfirmsOn").value(marked.plusDays(14).toString()));

        job.confirmOverdue(baghdad(marked.plusDays(13), "23:59"));
        assertThat(paymentState(id)).isEqualTo("MARKED_PAID");

        job.confirmOverdue(baghdad(marked.plusDays(14), "00:05"));
        assertThat(paymentState(id)).isEqualTo("CONFIRMED");
        assertThat(one("select confirmed_at is not null from payments where id = ?::uuid", Boolean.class, id)).isTrue();
        assertThat(audit("payment", id)).extracting(AuditLog::getAction, AuditLog::getFromState, AuditLog::getToState, AuditLog::getActorId)
                .contains(tuple("auto_confirmed", "MARKED_PAID", "CONFIRMED", null));
        assertThat(dealState(dealId)).isEqualTo("ACTIVE");

        job.confirmOverdue(baghdad(marked.plusDays(15), "00:05"));
        assertThat(audit("payment", id)).hasSize(2);
    }

    @Test
    @DisplayName("FR-26: a payment taken back or reported as not received is not confirmed, nor is one on a disputed deal")
    void leavesTheRestAlone() throws Exception {
        Account brand = approved("BRAND", "Zain Cafe");
        Account creator = approved("CREATOR", "Ali Eats");
        String dealId = activeDeal(brand, creator);
        String takenBack = payment(dealId, 1);
        String reported = payment(dealId, 2);
        markPaid(brand, takenBack).andExpect(status().isOk());
        markPaid(brand, reported).andExpect(status().isOk());
        unmark(brand, takenBack).andExpect(status().isOk());
        notReceived(creator, reported, "Nothing arrived").andExpect(status().isOk());
        String disputedDeal = activeDeal(brand, approved("CREATOR", "Sara Travels"));
        String frozen = payment(disputedDeal, 1);
        markPaid(brand, frozen).andExpect(status().isOk());
        asSystem("update deals set state = 'DISPUTED' where id = ?::uuid", disputedDeal);

        job.confirmOverdue(baghdad(TODAY.plusDays(40), "00:05"));

        assertThat(paymentState(takenBack)).isEqualTo("PENDING");
        assertThat(paymentState(reported)).isEqualTo("PENDING");
        assertThat(paymentState(frozen)).isEqualTo("MARKED_PAID");
        asSystem("update deals set state = 'ACTIVE' where id = ?::uuid", disputedDeal);
    }

    @Test
    @DisplayName("FR-22, FR-09: when the automatic confirmation was the last step, the deal completes and its closed campaign with it")
    void lastStepCompletesTheDeal() throws Exception {
        Account brand = approved("BRAND", "Zain Cafe");
        Account creator = approved("CREATOR", "Ali Eats");
        String campaign = campaign(brand, new Spec());
        String dealId = dealBetween(brand, creator, campaign, 250_000);
        lock(brand, creator, dealId);
        deliver(brand, creator, dealId);
        pay(brand, creator, payment(dealId, 1));
        markPaid(brand, payment(dealId, 2)).andExpect(status().isOk());
        asSystem("update campaigns set state = 'CLOSED', closed_at = now() where id = ?::uuid", campaign);

        job.confirmOverdue(baghdad(markedOn(payment(dealId, 2)).plusDays(14), "00:05"));

        assertThat(dealState(dealId)).isEqualTo("COMPLETED");
        assertThat(audit("deal", dealId)).extracting(AuditLog::getAction, AuditLog::getToState, AuditLog::getActorId)
                .contains(tuple("completed", "COMPLETED", null));
        assertThat(campaignState(campaign)).isEqualTo("COMPLETED");
        deal(creator, dealId).andExpect(jsonPath("$.deal.state").value("completed"))
                .andExpect(jsonPath("$.payments[1].state").value("confirmed"));
    }

    @Test
    @DisplayName("FR-22: the job also completes a deal with everything approved and confirmed that an earlier failure left active")
    void completesADealLeftBehind() throws Exception {
        Account brand = approved("BRAND", "Zain Cafe");
        Account creator = approved("CREATOR", "Ali Eats");
        String dealId = activeDeal(brand, creator);
        asSystem("update deliverables set state = 'APPROVED', post_url = ?, submitted_at = now(), approved_at = now() where deal_id = ?::uuid",
                REEL_LINK, dealId);
        asSystem("update payments set state = 'CONFIRMED', marked_paid_at = now(), confirmed_at = now() where deal_id = ?::uuid", dealId);

        job.confirmOverdue(baghdad(TODAY, "00:20"));

        assertThat(dealState(dealId)).isEqualTo("COMPLETED");
    }

    @Test
    @DisplayName("PY-03: a run as the timer makes it takes its own lock row")
    void scheduledRunTakesTheLock() {
        job.run();

        assertThat(one("select count(*) from shedlock where name = 'payment-auto-confirm' and lock_until > now()", Integer.class)).isOne();
    }

    private LocalDate markedOn(String paymentId) {
        return LocalDate.parse(one("select (marked_paid_at at time zone 'Asia/Baghdad')::date::text from payments where id = ?::uuid",
                String.class, paymentId));
    }

    private static Clock baghdad(LocalDate day, String time) {
        return Clock.fixed(day.atTime(LocalTime.parse(time)).atZone(CampaignRules.BAGHDAD).toInstant(), ZoneOffset.UTC);
    }
}
