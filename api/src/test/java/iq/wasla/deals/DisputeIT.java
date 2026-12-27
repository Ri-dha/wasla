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
import iq.wasla.campaigns.TestClock;
import iq.wasla.common.audit.AuditLog;
import iq.wasla.notifications.NotificationReminderJob;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** FR-24, PRD D7: raising a dispute and taking it back, and what a disputed deal refuses (THE-23 D-07). */
class DisputeIT extends DealsIntegrationTest {

    @Autowired
    PaymentAutoConfirmJob autoConfirm;

    @Autowired
    NotificationReminderJob reminders;

    @Test
    @DisplayName("FR-24: either side raises a dispute on an active or in-review deal; the deal is disputed and remembers its state, the other side and every admin are told, and the thread says so")
    void eitherSideRaisesOnARunningDeal() throws Exception {
        Account brand = approved("BRAND", "Zain Cafe");
        Account creator = approved("CREATOR", "Ali Eats");
        Account admin = admin("Huda Admin");
        String dealId = activeDeal(brand, creator);

        raiseDispute(creator, dealId, "  " + REASON + "  ").andExpect(status().isOk())
                .andExpect(jsonPath("$.deal.state").value("disputed"))
                .andExpect(jsonPath("$.nextStep").value("with_admin"))
                .andExpect(jsonPath("$.deal.dispute.raisedBy").value("creator"))
                .andExpect(jsonPath("$.deal.dispute.raisedByUserId").value(creator.id()))
                .andExpect(jsonPath("$.deal.dispute.reason").value(REASON))
                .andExpect(jsonPath("$.deal.dispute.previousState").value("active"))
                .andExpect(jsonPath("$.deal.dispute.raisedAt").isNotEmpty())
                .andExpect(jsonPath("$.deal.dispute.outcome").doesNotExist())
                .andExpect(jsonPath("$.deal.dispute.settledAt").doesNotExist())
                .andExpect(jsonPath("$.can.raiseDispute").value(false))
                .andExpect(jsonPath("$.can.withdrawDispute").value(true))
                .andExpect(jsonPath("$.can.settleDispute").value(false))
                .andExpect(jsonPath("$.can.sendMessage").value(true));
        deal(brand, dealId).andExpect(jsonPath("$.deal.dispute.reason").value(REASON))
                .andExpect(jsonPath("$.can.withdrawDispute").value(false))
                .andExpect(jsonPath("$.can.sendMessage").value(true));

        assertThat(one("select state_before_dispute from deals where id = ?::uuid", String.class, dealId)).isEqualTo("ACTIVE");
        assertThat(one("select dispute_raised_by::text from deals where id = ?::uuid", String.class, dealId)).isEqualTo(creator.id());
        assertThat(one("select count(*) from deal_disputes where deal_id = ?::uuid and outcome is null", Integer.class, dealId)).isEqualTo(1);
        assertThat(audit("deal", dealId)).extracting(AuditLog::getAction, AuditLog::getFromState, AuditLog::getToState,
                        row -> String.valueOf(row.getActorId()))
                .contains(tuple("dispute_raised", "ACTIVE", "DISPUTED", creator.id()));
        assertThat(systemEvents(brand, dealId)).endsWith("dispute_raised");
        assertThat(noticeKinds(brand.id(), dealId)).contains("dispute_raised");
        assertThat(noticeKinds(creator.id(), dealId)).doesNotContain("dispute_raised");
        assertThat(noticeKinds(admin.id(), dealId)).containsExactly("dispute_raised");
        assertThat(one("""
                select count(*) from users u where u.role = 'ADMIN' and u.status = 'ACTIVE' and not exists
                    (select 1 from notifications n where n.user_id = u.id and n.deal_id = ?::uuid and n.kind = 'dispute_raised')
                """, Integer.class, dealId)).isZero();

        Account sara = approved("CREATOR", "Sara Travels");
        String inReview = activeDeal(brand, sara);
        submit(sara, deliverable(inReview, 1)).andExpect(status().isOk());
        raiseDispute(brand, inReview, REASON).andExpect(status().isOk())
                .andExpect(jsonPath("$.deal.dispute.raisedBy").value("brand"))
                .andExpect(jsonPath("$.deal.dispute.previousState").value("in_review"));
    }

    @Test
    @DisplayName("FR-24, FR-03: no dispute on a deal that is negotiating, completed, cancelled or already disputed (409 invalid_state); a stranger gets 404 and an admin 403")
    void refusedOutsideARunningDeal() throws Exception {
        Account brand = approved("BRAND", "Zain Cafe");
        Account creator = approved("CREATOR", "Ali Eats");
        String negotiating = dealBetween(brand, creator);
        refused(raiseDispute(creator, negotiating, REASON), 409, "invalid_state");

        String cancelled = dealBetween(brand, approved("CREATOR", "Sara Travels"));
        cancel(brand, cancelled).andExpect(status().isOk());
        refused(raiseDispute(brand, cancelled, REASON), 409, "invalid_state");

        Account finisher = approved("CREATOR", "Omar Cooks");
        String completed = activeDeal(brand, finisher);
        finish(brand, finisher, completed);
        refused(raiseDispute(finisher, completed, REASON), 409, "invalid_state");

        Account third = approved("CREATOR", "Noor Style");
        String active = activeDeal(brand, third);
        refused(raiseDispute(approved("BRAND", "Other Brand"), active, REASON), 404, "deal_not_found");
        refused(raiseDispute(creator, active, REASON), 404, "deal_not_found");
        raiseDispute(admin("Huda Admin"), active, REASON).andExpect(status().isForbidden());
        assertThat(dealState(active)).isEqualTo("ACTIVE");

        raiseDispute(third, active, REASON).andExpect(status().isOk());
        refused(raiseDispute(brand, active, REASON), 409, "invalid_state");
        assertThat(one("select count(*) from deal_disputes where deal_id = ?::uuid", Integer.class, active)).isEqualTo(1);
    }

    @Test
    @DisplayName("FR-24: the reason is 20 to 1,000 characters after trimming, else 400 validation_failed on reason")
    void theReasonHasLimits() throws Exception {
        Account brand = approved("BRAND", "Zain Cafe");
        Account creator = approved("CREATOR", "Ali Eats");
        String dealId = activeDeal(brand, creator);

        for (String reason : new String[] {null, "", "   ", "x".repeat(19), "  " + "x".repeat(19) + "   ", "x".repeat(1001)}) {
            raiseDispute(creator, dealId, reason).andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("validation_failed"))
                    .andExpect(jsonPath("$.fields.reason").isNotEmpty());
        }
        assertThat(dealState(dealId)).isEqualTo("ACTIVE");

        raiseDispute(creator, dealId, "x".repeat(20)).andExpect(status().isOk());
        withdrawDispute(creator, dealId).andExpect(status().isOk());
        raiseDispute(brand, dealId, "y".repeat(1000)).andExpect(status().isOk())
                .andExpect(jsonPath("$.deal.dispute.reason").value("y".repeat(1000)));
    }

    @Test
    @DisplayName("FR-24: on a disputed deal every terms, deliverable and payment action is refused with 409 invalid_state, while both sides keep writing in the thread")
    void nothingMovesWhileDisputed() throws Exception {
        Account brand = approved("BRAND", "Zain Cafe");
        Account creator = approved("CREATOR", "Ali Eats");
        String dealId = activeDeal(brand, creator);
        String waiting = deliverable(dealId, 1);
        submit(creator, waiting).andExpect(status().isOk());
        String marked = payment(dealId, 1);
        String pending = payment(dealId, 2);
        markPaid(brand, marked).andExpect(status().isOk());
        raiseDispute(brand, dealId, REASON).andExpect(status().isOk());

        refused(edit(creator, dealId, terms(300_000)), 409, "invalid_state");
        refused(accept(creator, dealId, 1), 409, "invalid_state");
        refused(cancel(brand, dealId), 409, "invalid_state");
        refused(submit(creator, waiting), 409, "invalid_state");
        refused(approve(brand, waiting), 409, "invalid_state");
        refused(requestChanges(brand, waiting, "Brighter please"), 409, "invalid_state");
        refused(markPaid(brand, pending), 409, "invalid_state");
        refused(unmark(brand, marked), 409, "invalid_state");
        refused(confirm(creator, marked), 409, "invalid_state");
        refused(notReceived(creator, marked, "Nothing arrived"), 409, "invalid_state");

        deal(creator, dealId).andExpect(jsonPath("$.deal.state").value("disputed"))
                .andExpect(jsonPath("$.can.editTerms").value(false))
                .andExpect(jsonPath("$.can.cancel").value(false))
                .andExpect(jsonPath("$.deliverables[0].state").value("submitted"))
                .andExpect(jsonPath("$.deliverables[0].can.submit").value(false))
                .andExpect(jsonPath("$.payments[0].state").value("marked_paid"))
                .andExpect(jsonPath("$.payments[0].can.confirm").value(false))
                .andExpect(jsonPath("$.payments[0].autoConfirmsOn").doesNotExist());
        deal(brand, dealId).andExpect(jsonPath("$.deliverables[0].can.approve").value(false))
                .andExpect(jsonPath("$.payments[1].can.markPaid").value(false));

        send(brand, dealId, "Here is what I saw").andExpect(status().isCreated());
        send(creator, dealId, "And here is my side", uploaded(creator, "MESSAGE_ATTACHMENT")).andExpect(status().isCreated());
        messages(creator, dealId).andExpect(status().isOk());
    }

    @Test
    @DisplayName("FR-24, FR-26: the clock that confirms a marked payment stops while the deal is disputed and counts its days again from the return to work")
    void theConfirmClockStopsAndRestarts() throws Exception {
        Account brand = approved("BRAND", "Zain Cafe");
        Account creator = approved("CREATOR", "Ali Eats");
        String dealId = activeDeal(brand, creator);
        String id = payment(dealId, 1);
        LocalDate marked = TODAY.plusDays(1);
        TestClock.setBaghdad(marked + "T10:00:00");
        markPaid(brand, id).andExpect(status().isOk());
        TestClock.setBaghdad(marked.plusDays(10) + "T10:00:00");
        raiseDispute(creator, dealId, REASON).andExpect(status().isOk());

        autoConfirm.confirmOverdue(baghdad(marked.plusDays(14), "00:05"));
        reminders.remind(baghdad(marked.plusDays(12), "09:00"));
        assertThat(paymentState(id)).isEqualTo("MARKED_PAID");
        assertThat(noticeKinds(creator.id(), dealId)).doesNotContain("payment_confirm_soon");

        LocalDate resumed = marked.plusDays(20);
        TestClock.setBaghdad(resumed + "T10:00:00");
        withdrawDispute(creator, dealId).andExpect(status().isOk())
                .andExpect(jsonPath("$.deal.state").value("active"))
                .andExpect(jsonPath("$.payments[0].autoConfirmsOn").value(resumed.plusDays(14).toString()));

        autoConfirm.confirmOverdue(baghdad(resumed.plusDays(13), "23:59"));
        assertThat(paymentState(id)).isEqualTo("MARKED_PAID");
        reminders.remind(baghdad(resumed.plusDays(11), "09:00"));
        assertThat(one("""
                select params ->> 'detail' from notifications
                where user_id = ?::uuid and deal_id = ?::uuid and kind = 'payment_confirm_soon'
                """, String.class, creator.id(), dealId)).isEqualTo(resumed.plusDays(14).toString());

        autoConfirm.confirmOverdue(baghdad(resumed.plusDays(14), "00:05"));
        assertThat(paymentState(id)).isEqualTo("CONFIRMED");
    }

    @Test
    @DisplayName("FR-24: only the side that raised a dispute takes it back; the deal returns to its state, the other side and the admins are told, and a second dispute keeps its own reason and outcome")
    void takenBackAndRaisedAgain() throws Exception {
        Account brand = approved("BRAND", "Zain Cafe");
        Account creator = approved("CREATOR", "Ali Eats");
        Account admin = admin("Huda Admin");
        String dealId = activeDeal(brand, creator);
        submit(creator, deliverable(dealId, 1)).andExpect(status().isOk());
        refused(withdrawDispute(creator, dealId), 409, "invalid_state");
        raiseDispute(creator, dealId, REASON).andExpect(status().isOk());

        refused(withdrawDispute(brand, dealId), 403, "not_allowed");
        withdrawDispute(admin, dealId).andExpect(status().isForbidden());
        refused(withdrawDispute(approved("BRAND", "Other Brand"), dealId), 404, "deal_not_found");
        assertThat(dealState(dealId)).isEqualTo("DISPUTED");

        withdrawDispute(creator, dealId).andExpect(status().isOk())
                .andExpect(jsonPath("$.deal.state").value("in_review"))
                .andExpect(jsonPath("$.deal.dispute.outcome").value("withdrawn"))
                .andExpect(jsonPath("$.deal.dispute.settledAt").isNotEmpty())
                .andExpect(jsonPath("$.can.raiseDispute").value(true))
                .andExpect(jsonPath("$.can.withdrawDispute").value(false));
        assertThat(one("select dispute_reason is null and state_before_dispute is null from deals where id = ?::uuid",
                Boolean.class, dealId)).isTrue();
        assertThat(audit("deal", dealId)).extracting(AuditLog::getAction, AuditLog::getFromState, AuditLog::getToState)
                .contains(tuple("dispute_withdrawn", "DISPUTED", "IN_REVIEW"));
        assertThat(systemEvents(brand, dealId)).endsWith("dispute_raised", "dispute_withdrawn");
        assertThat(noticeKinds(brand.id(), dealId)).contains("dispute_withdrawn");
        assertThat(noticeKinds(creator.id(), dealId)).doesNotContain("dispute_withdrawn");
        assertThat(noticeKinds(admin.id(), dealId)).containsExactly("dispute_raised", "dispute_withdrawn");
        approve(brand, deliverable(dealId, 1)).andExpect(status().isOk());

        String second = "The second payment is two weeks late now.";
        raiseDispute(brand, dealId, second).andExpect(status().isOk())
                .andExpect(jsonPath("$.deal.dispute.reason").value(second))
                .andExpect(jsonPath("$.deal.dispute.raisedBy").value("brand"))
                .andExpect(jsonPath("$.deal.dispute.previousState").value("active"))
                .andExpect(jsonPath("$.deal.dispute.outcome").doesNotExist());
        settle(admin, dealId, "return_to_active", "Pay by Sunday.").andExpect(status().isOk());

        assertThat(disputes(dealId)).containsExactly(
                tuple(REASON, "IN_REVIEW", "WITHDRAWN", null),
                tuple(second, "ACTIVE", "RETURN_TO_ACTIVE", "Pay by Sunday."));
    }

    private static Clock baghdad(LocalDate day, String time) {
        return Clock.fixed(day.atTime(LocalTime.parse(time)).atZone(CampaignRules.BAGHDAD).toInstant(), ZoneOffset.UTC);
    }
}
