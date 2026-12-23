package iq.wasla.deals;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import iq.wasla.accounts.User;
import iq.wasla.common.rls.RlsContext;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** NFR-03, FR-03, FR-17: row-level security and the database rules on deals (V017). */
class DealRlsIT extends DealRlsSupport {

    private static final String OPEN = "insert into deals (campaign_id, brand_profile_id, creator_profile_id, application_id) values (?, ?, ?, ?)";

    @Autowired
    DealRepository deals;

    @Test
    @DisplayName("NFR-03, FR-03: the deal's brand and creator read it; a third brand, a third creator and a request with no user do not; an admin reads all")
    void onlyThePartiesAndAdminsRead() {
        UUID deal = deal();

        for (User party : new User[] {brand, creator, admin}) {
            signInAs(party);
            assertThat(deals.findById(deal)).isPresent();
        }
        for (User stranger : new User[] {otherBrand, otherCreator}) {
            signInAs(stranger);
            assertThat(deals.findById(deal)).isEmpty();
            assertThat(deals.findAll()).isEmpty();
            assertThat(update("update deals set state = 'CANCELLED', cancelled_at = now() where id = ?", deal)).isZero();
        }
        clearSecurityContext();
        assertThat(deals.findAll()).isEmpty();
    }

    @Test
    @DisplayName("NFR-03: an admin changes no deal and nobody deletes one")
    void adminOnlyReads() {
        UUID deal = deal();

        signInAs(admin);
        assertThat(update("update deals set state = 'CANCELLED', cancelled_at = now() where id = ?", deal)).isZero();
        for (User user : new User[] {admin, brand, creator}) {
            signInAs(user);
            assertThatThrownBy(() -> update("delete from deals where id = ?", deal))
                    .rootCause().hasMessageContaining("permission denied");
        }
    }

    @Test
    @DisplayName("FR-17: a party opens a deal only for an accepted application between the same campaign, brand and creator, once")
    void partiesOpenOnlyForAnAcceptedApplication() {
        UUID otherCampaign = openCampaign(otherBrandProfile);
        UUID pending = pendingApplication(campaign, otherCreatorProfile);

        signInAs(otherBrand);
        assertThatThrownBy(() -> update(OPEN, campaign, brandProfile, creatorProfile, application))
                .rootCause().hasMessageContaining("row-level security");
        signInAs(brand);
        assertThatThrownBy(() -> update(OPEN, otherCampaign, brandProfile, creatorProfile, application))
                .rootCause().hasMessageContaining("row-level security");
        assertThatThrownBy(() -> update(OPEN, campaign, brandProfile, otherCreatorProfile, application))
                .rootCause().hasMessageContaining("row-level security");
        assertThatThrownBy(() -> update(OPEN, campaign, brandProfile, otherCreatorProfile, pending))
                .rootCause().hasMessageContaining("row-level security");
        assertThatThrownBy(() -> update(
                "insert into deals (campaign_id, brand_profile_id, creator_profile_id, application_id, state, started_at)"
                        + " values (?, ?, ?, ?, 'ACTIVE', now())", campaign, brandProfile, creatorProfile, application))
                .rootCause().hasMessageContaining("row-level security");

        assertThat(update(OPEN, campaign, brandProfile, creatorProfile, application)).isOne();
        signInAs(creator);
        assertThatThrownBy(() -> update(OPEN, campaign, brandProfile, creatorProfile, application))
                .rootCause().hasMessageContaining("deals_application_key");
    }

    @Test
    @DisplayName("FR-17: the creator opens the deal of an invitation they accepted")
    void creatorOpensToo() {
        signInAs(creator);
        assertThat(update(OPEN, campaign, brandProfile, creatorProfile, application)).isOne();
    }

    @Test
    @DisplayName("FR-19, PRD D7: a party moves a negotiating deal only to active or cancelled, and no other state anywhere")
    void partiesMoveOnlyAsTheGuardAllows() {
        for (User party : new User[] {brand, creator}) {
            UUID deal = freshDeal();
            signInAs(party);
            for (String state : new String[] {"IN_REVIEW", "DISPUTED"}) {
                assertThatThrownBy(() -> update("update deals set state = ? where id = ?", state, deal))
                        .rootCause().hasMessageContaining("a party cannot move a deal from NEGOTIATING to " + state);
            }
            assertThatThrownBy(() -> update("update deals set state = 'COMPLETED', completed_at = now() where id = ?", deal))
                    .rootCause().hasMessageContaining("only the system completes a deal");
            assertThatThrownBy(() -> update("update deals set state = 'CANCELLED' where id = ?", deal))
                    .rootCause().hasMessageContaining("cancelling changes nothing but the state and its time");
            assertThatThrownBy(() -> update("update deals set state = 'ACTIVE', started_at = now() where id = ?", deal))
                    .rootCause().hasMessageContaining("a deal starts with its locked terms version");
            assertThat(update("update deals set state = 'CANCELLED', cancelled_at = now() where id = ?", deal)).isOne();
            for (String state : new String[] {"NEGOTIATING", "ACTIVE", "IN_REVIEW", "DISPUTED"}) {
                assertThatThrownBy(() -> update("update deals set state = ? where id = ?", state, deal))
                        .rootCause().hasMessageContaining("a party cannot move a deal from CANCELLED to " + state);
            }
        }

        for (String from : new String[] {"ACTIVE", "IN_REVIEW", "COMPLETED", "DISPUTED"}) {
            UUID deal = freshDeal();
            asSystem("update deals set state = 'ACTIVE', locked_version = 1, started_at = now() where id = ?", deal);
            asSystem("update deals set state = ?, completed_at = case when ? = 'COMPLETED' then now() end where id = ?", from, from, deal);
            signInAs(brand);
            for (String to : new String[] {"NEGOTIATING", "ACTIVE", "IN_REVIEW", "COMPLETED", "CANCELLED", "DISPUTED"}) {
                boolean running = Set.of("ACTIVE", "IN_REVIEW").containsAll(List.of(from, to));
                if (!to.equals(from) && !running) {
                    assertThatThrownBy(() -> update("update deals set state = ?, cancelled_at = now() where id = ?", to, deal))
                            .rootCause().hasMessageContaining(to.equals("COMPLETED") ? "only the system completes a deal"
                                    : "a party cannot move a deal from " + from + " to " + to);
                }
            }
        }
    }

    @Test
    @DisplayName("FR-03: a party changes nothing else on a deal: not its sides, its times or its dispute")
    void partiesEditNothingElse() {
        UUID deal = deal();
        signInAs(brand);

        assertThatThrownBy(() -> update("update deals set brand_profile_id = ? where id = ?", otherBrandProfile, deal))
                .rootCause().hasMessageContaining("cannot change");
        for (String change : new String[] {"started_at = now()", "completed_at = now()", "cancelled_at = now()",
                "dispute_reason = 'Late'", "dispute_raised_at = now()", "state_before_dispute = 'ACTIVE'", "current_version = 3"}) {
            assertThatThrownBy(() -> update("update deals set " + change + " where id = ?", deal))
                    .rootCause().hasMessageContaining("a party changes only the terms version");
        }
        assertThatThrownBy(() -> update(
                "update deals set state = 'CANCELLED', cancelled_at = now(), dispute_reason = 'Late' where id = ?", deal))
                .rootCause().hasMessageContaining("cancelling changes nothing but the state and its time");
    }

    @Test
    @DisplayName("FR-17: the states, one deal per application and no locked version while negotiating are checked by the database")
    void databaseChecks() {
        UUID deal = deal();

        assertThatThrownBy(() -> asSystem("update deals set state = 'PAUSED' where id = ?", deal))
                .rootCause().hasMessageContaining("deals_state_check");
        assertThatThrownBy(() -> asSystem("update deals set locked_version = 1 where id = ?", deal))
                .rootCause().hasMessageContaining("deals_negotiating_unlocked");
        assertThatThrownBy(() -> asSystem("update deals set state = 'ACTIVE', locked_version = 2 where id = ?", deal))
                .rootCause().hasMessageContaining("deals_locked_is_current");
        assertThatThrownBy(this::deal).rootCause().hasMessageContaining("deals_application_key");
    }

    private UUID freshDeal() {
        UUID extraCampaign = openCampaign(brandProfile);
        return deal(extraCampaign, brandProfile, creatorProfile, acceptedApplication(extraCampaign, creatorProfile));
    }

    private UUID pendingApplication(UUID campaignId, UUID profileId) {
        return RlsContext.asSystem(tx, () -> jdbc.queryForObject("""
                insert into applications (campaign_id, creator_profile_id, pitch, proposed_price)
                values (?, ?, 'Pitch', 250000) returning id
                """, UUID.class, campaignId, profileId));
    }
}
