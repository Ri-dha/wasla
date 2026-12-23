package iq.wasla.deals;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;

import iq.wasla.common.audit.AuditLog;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** PRD D7: either side cancels a deal while it is negotiating, and only then (THE-18 D-07). */
class DealCancelIT extends DealsIntegrationTest {

    @Test
    @DisplayName("PRD D7: the brand or the creator cancels a negotiating deal; it is audited and nothing more can be done on it")
    void eitherSideCancelsWhileNegotiating() throws Exception {
        Account brand = approved("BRAND", "Zain Cafe");
        String campaign = campaign(brand, new Spec());

        for (boolean byBrand : new boolean[] {true, false}) {
            Account creator = approved("CREATOR", "Ali Eats");
            Account canceller = byBrand ? brand : creator;
            Account other = byBrand ? creator : brand;
            String dealId = dealBetween(brand, creator, campaign, 250_000);
            accept(other, dealId, 1).andExpect(status().isOk());

            cancel(canceller, dealId)
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.deal.id").value(dealId))
                    .andExpect(jsonPath("$.deal.state").value("cancelled"))
                    .andExpect(jsonPath("$.deal.cancelledAt").isNotEmpty())
                    .andExpect(jsonPath("$.deal.lockedVersion").doesNotExist())
                    .andExpect(jsonPath("$.nextStep").value("cancelled"))
                    .andExpect(jsonPath("$.can.editTerms").value(false))
                    .andExpect(jsonPath("$.can.acceptTerms").value(false))
                    .andExpect(jsonPath("$.can.cancel").value(false));

            deal(other, dealId).andExpect(jsonPath("$.deal.state").value("cancelled"));
            for (Account party : new Account[] {brand, creator}) {
                refused(cancel(party, dealId), 409, "invalid_state");
                refused(edit(party, dealId, terms(300_000)), 409, "invalid_state");
                refused(accept(party, dealId, 1), 409, "invalid_state");
            }
            assertThat(audit("deal", dealId)).extracting(AuditLog::getAction, AuditLog::getFromState, AuditLog::getToState, AuditLog::getActorId)
                    .containsExactly(tuple("opened", null, "NEGOTIATING", UUID.fromString(brand.id())),
                            tuple("cancelled", "NEGOTIATING", "CANCELLED", UUID.fromString(canceller.id())));
            assertThat(one("select count(*) from deliverables where deal_id = ?::uuid", Integer.class, dealId)).isZero();
            assertThat(one("select count(*) from payments where deal_id = ?::uuid", Integer.class, dealId)).isZero();
        }
    }

    @Test
    @DisplayName("PRD D7: once a deal is active neither side can cancel it, and no other state can be cancelled either")
    void refusedOnceActive() throws Exception {
        Account brand = approved("BRAND", "Zain Cafe");
        Account creator = approved("CREATOR", "Ali Eats");
        String dealId = dealBetween(brand, creator);
        lock(brand, creator, dealId);

        for (String state : new String[] {"IN_REVIEW", "DISPUTED", "ACTIVE", "COMPLETED"}) {
            asSystem("update deals set state = ?, completed_at = case when ? = 'COMPLETED' then now() end where id = ?::uuid",
                    state, state, dealId);
            for (Account party : new Account[] {brand, creator}) {
                refused(cancel(party, dealId), 409, "invalid_state");
            }
            assertThat(dealState(dealId)).isEqualTo(state);
        }
        assertThat(one("select cancelled_at is null from deals where id = ?::uuid", Boolean.class, dealId)).isTrue();
        assertThat(audit("deal", dealId)).extracting(AuditLog::getAction).containsExactly("opened", "started");
    }
}
