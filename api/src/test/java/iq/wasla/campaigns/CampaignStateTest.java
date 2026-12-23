package iq.wasla.campaigns;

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

/** FR-09, PRD C2: campaign state moves only draft, open, closed, completed. */
class CampaignStateTest {

    private static final Instant NOW = Instant.parse("2027-03-12T09:00:00Z");
    private static final Map<CampaignState, Set<CampaignState>> ALLOWED = Map.of(
            CampaignState.DRAFT, Set.of(CampaignState.OPEN),
            CampaignState.OPEN, Set.of(CampaignState.CLOSED),
            CampaignState.CLOSED, Set.of(CampaignState.COMPLETED),
            CampaignState.COMPLETED, Set.of());

    private final AuditLogService audit = mock(AuditLogService.class);
    private final CampaignStateMachine machine = new CampaignStateMachine(audit, Clock.fixed(NOW, ZoneOffset.UTC));

    @Test
    @DisplayName("FR-09: every pair of states is allowed or refused as the SRS says")
    void everyPairOfStates() {
        for (CampaignState from : CampaignState.values()) {
            for (CampaignState to : CampaignState.values()) {
                assertThat(from.canMoveTo(to)).as("%s to %s", from, to).isEqualTo(ALLOWED.get(from).contains(to));
            }
        }
    }

    @Test
    @DisplayName("FR-09: an allowed move changes the state, stamps the time and writes one audit row")
    void allowedMovesAreAudited() {
        Campaign campaign = new Campaign(UUID.randomUUID(), "Eid sweets box");

        machine.move(campaign, CampaignState.OPEN, "published");
        assertThat(campaign.getState()).isEqualTo(CampaignState.OPEN);
        assertThat(campaign.getPublishedAt()).isEqualTo(NOW);
        assertThat(campaign.getClosedAt()).isNull();
        verify(audit).record("campaign", campaign.getId(), "published", "DRAFT", "OPEN");

        machine.move(campaign, CampaignState.CLOSED, "closed");
        assertThat(campaign.getState()).isEqualTo(CampaignState.CLOSED);
        assertThat(campaign.getClosedAt()).isEqualTo(NOW);
        verify(audit).record("campaign", campaign.getId(), "closed", "OPEN", "CLOSED");

        machine.moveAsSystem(campaign, CampaignState.COMPLETED, "completed");
        assertThat(campaign.getState()).isEqualTo(CampaignState.COMPLETED);
        verify(audit).recordAsSystem("campaign", campaign.getId(), "completed", "CLOSED", "COMPLETED");
    }

    @Test
    @DisplayName("FR-09: a refused move answers 409 invalid_state, changes nothing and writes no audit row")
    void refusedMovesChangeNothing() {
        for (CampaignState from : CampaignState.values()) {
            for (CampaignState to : CampaignState.values()) {
                if (ALLOWED.get(from).contains(to)) {
                    continue;
                }
                Campaign campaign = in(from);
                assertThatThrownBy(() -> machine.move(campaign, to, "moved"))
                        .isInstanceOfSatisfying(ApiException.class, e -> {
                            assertThat(e.status()).isEqualTo(HttpStatus.CONFLICT);
                            assertThat(e.code()).isEqualTo("invalid_state");
                        });
                assertThat(campaign.getState()).isEqualTo(from);
            }
        }
        verifyNoInteractions(audit);
    }

    private static Campaign in(CampaignState state) {
        Campaign campaign = new Campaign(UUID.randomUUID(), "Eid sweets box");
        for (CampaignState step : CampaignState.values()) {
            if (step.ordinal() > 0 && step.ordinal() <= state.ordinal()) {
                campaign.enter(step, NOW);
            }
        }
        return campaign;
    }
}
