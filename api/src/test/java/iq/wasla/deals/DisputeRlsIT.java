package iq.wasla.deals;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.UUID;

import iq.wasla.accounts.User;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** NFR-03, FR-03, FR-24: row-level security on deal_disputes and who the dispute functions of V033 answer to. */
class DisputeRlsIT extends DealRlsSupport {

    private static final String REASON = "The reel was posted without the product in it.";

    @Autowired
    DealDisputeRepository disputes;

    @Test
    @DisplayName("NFR-03, FR-03: the two parties and an admin read a deal's disputes; a third brand, a third creator and nobody signed in read none")
    void onlyThePartiesAndAdminsRead() {
        UUID deal = disputedDeal();

        for (User reader : new User[] {brand, creator, admin}) {
            signInAs(reader);
            assertThat(disputes.findByDealIdOrderByRaisedAtAsc(deal)).hasSize(1);
            assertThat(disputes.findNewestOf(List.of(deal))).hasSize(1);
        }
        for (User stranger : new User[] {otherBrand, otherCreator}) {
            signInAs(stranger);
            assertThat(disputes.findAll()).isEmpty();
        }
        clearSecurityContext();
        assertThat(disputes.findAll()).isEmpty();
    }

    @Test
    @DisplayName("NFR-03: neither side, nor an admin, writes a dispute's row, changes its outcome or deletes it; nor do they move a deal into or out of a dispute by hand")
    void nobodyWritesARow() {
        UUID deal = disputedDeal();
        UUID running = otherLockedDeal();

        for (User user : new User[] {brand, creator, admin, otherCreator}) {
            signInAs(user);
            assertThatThrownBy(() -> update("""
                    insert into deal_disputes (deal_id, raised_by, raised_party, reason, state_before, raised_at)
                    values (?, ?, 'BRAND', ?, 'ACTIVE', now())
                    """, running, user.getId(), REASON)).rootCause().hasMessageContaining("row-level security");
            assertThat(update("update deal_disputes set outcome = 'CANCEL', note = 'Mine', settled_at = now() where deal_id = ?", deal))
                    .isZero();
            assertThat(update("update deal_disputes set reason = ? where deal_id = ?", REASON + " And more.", deal)).isZero();
            assertThatThrownBy(() -> update("delete from deal_disputes where deal_id = ?", deal))
                    .rootCause().hasMessageContaining("permission denied");
        }
        for (User party : new User[] {brand, otherCreator}) {
            signInAs(party);
            assertThatThrownBy(() -> update("""
                    update deals set state = 'DISPUTED', dispute_reason = ?, dispute_raised_by = ?, dispute_raised_at = now(),
                                     state_before_dispute = 'ACTIVE' where id = ?
                    """, REASON, party.getId(), running)).rootCause().hasMessageContaining("a party cannot move a deal");
            assertThatThrownBy(() -> update("update payments set closed_by_admin_at = now() where deal_id = ?", running))
                    .rootCause().hasMessageContaining("only the settlement of a dispute closes a payment");
        }
        for (User party : new User[] {brand, creator}) {
            signInAs(party);
            for (String to : new String[] {"ACTIVE", "CANCELLED", "COMPLETED"}) {
                assertThatThrownBy(() -> update("update deals set state = ?, completed_at = now(), cancelled_at = now() where id = ?", to, deal))
                        .rootCause().hasMessageMatching("(?s).*(a party cannot move a deal|only the system completes).*");
            }
        }
        signInAs(admin);
        assertThat(update("update deals set state = 'CANCELLED', cancelled_at = now() where id = ?", deal)).isZero();
        assertThat(count("select count(*) from deal_disputes where deal_id = ? and outcome is null", deal)).isEqualTo(1);
    }

    @Test
    @DisplayName("FR-24, FR-03: the functions check their caller: only a party raises, only the user who raised takes back, only an admin settles")
    void theFunctionsCheckTheirCaller() {
        UUID running = otherLockedDeal();
        for (User outsider : new User[] {admin, otherBrand, creator}) {
            signInAs(outsider);
            assertThatThrownBy(() -> count("select count(app.raise_dispute(?, ?, now()))", running, REASON))
                    .rootCause().hasMessageContaining("only the deal's brand or creator raises a dispute");
        }
        signInAs(otherCreator);
        assertThatThrownBy(() -> count("select count(app.raise_dispute(?, 'Too short', now()))", running))
                .rootCause().hasMessageContaining("deal_disputes_reason_check");

        UUID deal = disputedDeal();
        signInAs(creator);
        assertThatThrownBy(() -> count("select count(app.withdraw_dispute(?, now()))", deal))
                .rootCause().hasMessageContaining("only the side that raised a dispute takes it back");
        for (User user : new User[] {brand, creator, otherBrand}) {
            signInAs(user);
            assertThatThrownBy(() -> count("select count(app.settle_dispute(?, 'CANCEL', 'Mine', now()))", deal))
                    .rootCause().hasMessageContaining("only an admin settles a dispute");
        }
        signInAs(otherBrand);
        assertThatThrownBy(() -> count("select count(app.withdraw_dispute(?, now()))", deal))
                .rootCause().hasMessageContaining("only the side that raised a dispute takes it back");

        signInAs(admin);
        Boolean settled = tx.execute(s -> jdbc.queryForObject("select app.settle_dispute(?, 'CANCEL', 'Settled', now())", Boolean.class, deal));
        Boolean again = tx.execute(s -> jdbc.queryForObject("select app.settle_dispute(?, 'CANCEL', 'Again', now())", Boolean.class, deal));
        assertThat(settled).isTrue();
        assertThat(again).isFalse();
        signInAs(brand);
        assertThat(count("select count(*) from payments where deal_id = ? and closed_by_admin_at is not null", deal)).isEqualTo(2);
        assertThatThrownBy(() -> update("update payments set state = 'MARKED_PAID', marked_paid_at = now() where deal_id = ?", deal))
                .rootCause().hasMessageContaining("never changes");
        clearSecurityContext();
        assertThatThrownBy(() -> asSystem("update payments set state = 'MARKED_PAID', marked_paid_at = now() where deal_id = ?", deal))
                .rootCause().hasMessageContaining("never changes");
    }

    /** The first brand's deal, disputed by that brand through the function. */
    private UUID disputedDeal() {
        UUID deal = lockedDeal();
        signInAs(brand);
        UUID dispute = tx.execute(s -> jdbc.queryForObject("select app.raise_dispute(?, ?, now())", UUID.class, deal, REASON));
        assertThat(dispute).isNotNull();
        clearSecurityContext();
        return deal;
    }

    /** A second running deal of the first brand, with the other creator. */
    private UUID otherLockedDeal() {
        UUID deal = deal(campaign, brandProfile, otherCreatorProfile, acceptedApplication(campaign, otherCreatorProfile));
        firstTerms(deal);
        asSystem("update contract_terms set accepted_by_brand_at = now(), accepted_by_creator_at = now(), locked_at = now() where deal_id = ?", deal);
        asSystem("update deals set state = 'ACTIVE', locked_version = 1, started_at = now() where id = ?", deal);
        return deal;
    }
}
