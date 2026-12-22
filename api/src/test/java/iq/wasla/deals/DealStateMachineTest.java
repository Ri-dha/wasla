package iq.wasla.deals;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import iq.wasla.common.audit.AuditLogService;
import iq.wasla.common.web.ApiException;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.test.util.ReflectionTestUtils;

/** FR-17, FR-19, PRD D7: a negotiating deal becomes active or cancelled; nothing else moves yet (THE-18 D-04). */
class DealStateMachineTest {

    private static final Instant NOW = Instant.parse("2027-03-12T09:00:00Z");
    private static final Map<DealState, Set<DealState>> ALLOWED = Map.of(
            DealState.NEGOTIATING, Set.of(DealState.ACTIVE, DealState.CANCELLED),
            DealState.ACTIVE, Set.of(),
            DealState.IN_REVIEW, Set.of(),
            DealState.COMPLETED, Set.of(),
            DealState.CANCELLED, Set.of(),
            DealState.DISPUTED, Set.of());

    private final AuditLogService audit = mock(AuditLogService.class);
    private final DealStateMachine machine = new DealStateMachine(audit, Clock.fixed(NOW, ZoneOffset.UTC));

    @Test
    @DisplayName("FR-19, PRD D7: every pair of states is allowed or refused: only negotiating to active and negotiating to cancelled pass")
    void everyPairOfStates() {
        for (DealState from : DealState.values()) {
            for (DealState to : DealState.values()) {
                assertThat(from.canMoveTo(to)).as("%s to %s", from, to).isEqualTo(ALLOWED.get(from).contains(to));
            }
        }
    }

    @Test
    @DisplayName("FR-19: starting a deal locks its current version, stamps the start and writes one audit row")
    void startingIsAudited() {
        Deal deal = in(DealState.NEGOTIATING);
        deal.newVersion(3);

        machine.move(deal, DealState.ACTIVE, "started");

        assertThat(deal.getState()).isEqualTo(DealState.ACTIVE);
        assertThat(deal.getLockedVersion()).isEqualTo(3);
        assertThat(deal.getStartedAt()).isEqualTo(NOW);
        assertThat(deal.getCancelledAt()).isNull();
        verify(audit).record("deal", deal.getId(), "started", "NEGOTIATING", "ACTIVE");
    }

    @Test
    @DisplayName("PRD D7: cancelling a negotiating deal stamps the time, locks nothing and writes one audit row")
    void cancellingIsAudited() {
        Deal deal = in(DealState.NEGOTIATING);

        machine.move(deal, DealState.CANCELLED, "cancelled");

        assertThat(deal.getState()).isEqualTo(DealState.CANCELLED);
        assertThat(deal.getCancelledAt()).isEqualTo(NOW);
        assertThat(deal.getLockedVersion()).isNull();
        assertThat(deal.getStartedAt()).isNull();
        verify(audit).record("deal", deal.getId(), "cancelled", "NEGOTIATING", "CANCELLED");
    }

    @Test
    @DisplayName("FR-19, PRD D7: a refused move answers 409 invalid_state, changes nothing and writes no audit row")
    void refusedMovesChangeNothing() {
        for (DealState from : DealState.values()) {
            for (DealState to : DealState.values()) {
                if (ALLOWED.get(from).contains(to)) {
                    continue;
                }
                Deal deal = in(from);
                assertThatThrownBy(() -> machine.move(deal, to, "moved")).as("%s to %s", from, to)
                        .isInstanceOfSatisfying(ApiException.class, e -> {
                            assertThat(e.status()).isEqualTo(HttpStatus.CONFLICT);
                            assertThat(e.code()).isEqualTo("invalid_state");
                        });
                assertThat(deal.getState()).isEqualTo(from);
                assertThat(deal.getStartedAt()).isNull();
                assertThat(deal.getCancelledAt()).isNull();
            }
        }
        verifyNoInteractions(audit);
    }

    private static Deal in(DealState state) {
        Deal deal = new Deal(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID());
        ReflectionTestUtils.setField(deal, "state", state);
        return deal;
    }
}
