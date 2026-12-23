package iq.wasla.deals;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import iq.wasla.common.audit.AuditLog;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** FR-22, PRD D5: a deal completes when every deliverable is approved and every payment is confirmed (THE-20 DL-04). */
class DealCompletionIT extends DealsIntegrationTest {

    @Autowired
    DealCompletion completion;

    @Test
    @DisplayName("FR-22: with the work approved first, the deal completes on the last confirmation and not before; the system is the actor")
    void lastConfirmationCompletes() throws Exception {
        Account brand = approved("BRAND", "Zain Cafe");
        Account creator = approved("CREATOR", "Ali Eats");
        String dealId = activeDeal(brand, creator);

        deliver(brand, creator, dealId);
        assertThat(dealState(dealId)).isEqualTo("ACTIVE");
        pay(brand, creator, payment(dealId, 1));
        markPaid(brand, payment(dealId, 2)).andExpect(status().isOk());
        assertThat(dealState(dealId)).isEqualTo("ACTIVE");
        deal(brand, dealId).andExpect(jsonPath("$.deal.completedAt").value(org.hamcrest.Matchers.nullValue()));

        confirm(creator, payment(dealId, 2)).andExpect(status().isOk()).andExpect(jsonPath("$.state").value("confirmed"));

        assertThat(dealState(dealId)).isEqualTo("COMPLETED");
        for (Account party : new Account[] {brand, creator}) {
            deal(party, dealId).andExpect(jsonPath("$.deal.state").value("completed"))
                    .andExpect(jsonPath("$.deal.completedAt").isNotEmpty())
                    .andExpect(jsonPath("$.nextStep").value("paid_and_confirmed"))
                    .andExpect(jsonPath("$.totals.confirmed").value(250_000))
                    .andExpect(jsonPath("$.totals.outstanding").value(0))
                    .andExpect(jsonPath("$.payments[1].can.unmark").value(false))
                    .andExpect(jsonPath("$.deliverables[0].can.submit").value(false));
            myDeals(party, "completed").andExpect(jsonPath("$.rows", hasSize(1)))
                    .andExpect(jsonPath("$.rows[0].deal.id").value(dealId))
                    .andExpect(jsonPath("$.counts.completed").value(1))
                    .andExpect(jsonPath("$.counts.active").value(0));
        }
        assertThat(audit("deal", dealId)).extracting(AuditLog::getAction, AuditLog::getFromState, AuditLog::getToState, AuditLog::getActorId)
                .endsWith(tuple("completed", "ACTIVE", "COMPLETED", null));
        refused(cancel(brand, dealId), 409, "invalid_state");
        refused(submit(creator, deliverable(dealId, 1)), 409, "invalid_state");
    }

    @Test
    @DisplayName("FR-22: with the payments confirmed first, the deal completes on the last approval, straight from in review")
    void lastApprovalCompletes() throws Exception {
        Account brand = approved("BRAND", "Zain Cafe");
        Account creator = approved("CREATOR", "Ali Eats");
        String dealId = activeDeal(brand, creator);

        pay(brand, creator, payment(dealId, 1));
        pay(brand, creator, payment(dealId, 2));
        assertThat(dealState(dealId)).isEqualTo("ACTIVE");
        deal(creator, dealId).andExpect(jsonPath("$.nextStep").value("submit_deliverable"));
        submit(creator, deliverable(dealId, 1)).andExpect(status().isOk());
        assertThat(dealState(dealId)).isEqualTo("IN_REVIEW");
        requestChanges(brand, deliverable(dealId, 1), "Brighter").andExpect(status().isOk());
        assertThat(dealState(dealId)).isEqualTo("ACTIVE");
        submit(creator, deliverable(dealId, 1)).andExpect(status().isOk());

        approve(brand, deliverable(dealId, 1)).andExpect(status().isOk()).andExpect(jsonPath("$.state").value("approved"));

        assertThat(dealState(dealId)).isEqualTo("COMPLETED");
        assertThat(audit("deal", dealId)).extracting(AuditLog::getAction, AuditLog::getFromState, AuditLog::getToState)
                .endsWith(tuple("review_finished", "IN_REVIEW", "ACTIVE"), tuple("completed", "ACTIVE", "COMPLETED"));
    }

    @Test
    @DisplayName("FR-22: a cancelled deal never completes, and nor does a negotiating or disputed one")
    void onlyARunningDealCompletes() throws Exception {
        Account brand = approved("BRAND", "Zain Cafe");
        Account creator = approved("CREATOR", "Ali Eats");
        String cancelled = dealBetween(brand, creator);
        cancel(creator, cancelled).andExpect(status().isOk());
        String negotiating = dealBetween(brand, approved("CREATOR", "Sara Travels"));
        String disputed = activeDeal(brand, approved("CREATOR", "Omar Cooks"));
        asSystem("update deliverables set state = 'APPROVED', post_url = ?, submitted_at = now(), approved_at = now() where deal_id = ?::uuid",
                REEL_LINK, disputed);
        asSystem("update payments set state = 'CONFIRMED', marked_paid_at = now(), confirmed_at = now() where deal_id = ?::uuid", disputed);
        asSystem("update deals set state = 'DISPUTED' where id = ?::uuid", disputed);

        for (String dealId : new String[] {cancelled, negotiating, disputed}) {
            completion.settle(java.util.UUID.fromString(dealId));
        }

        assertThat(dealState(cancelled)).isEqualTo("CANCELLED");
        assertThat(dealState(negotiating)).isEqualTo("NEGOTIATING");
        assertThat(dealState(disputed)).isEqualTo("DISPUTED");
        assertThat(audit("deal", cancelled)).extracting(AuditLog::getAction).containsExactly("opened", "cancelled");
    }
}
