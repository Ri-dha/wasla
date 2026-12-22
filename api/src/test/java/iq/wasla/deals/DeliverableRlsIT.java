package iq.wasla.deals;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import iq.wasla.accounts.User;
import iq.wasla.profiles.DeliverableFormat;
import iq.wasla.profiles.Platform;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** NFR-03, FR-03, FR-19: row-level security on deliverables and their creation when a deal starts (V019). */
class DeliverableRlsIT extends DealRlsSupport {

    @Autowired
    DeliverableRepository deliverables;

    @Test
    @DisplayName("FR-19: a deal that starts gets one deliverable per deliverable of its locked terms, and none before")
    void createdWhenTheDealStarts() {
        UUID deal = deal();
        firstTerms(deal);
        signInAs(brand);
        assertThat(deliverables.findByDealIdInOrderByDealIdAscPositionAsc(List.of(deal))).isEmpty();
        update("update contract_terms set accepted_by_brand_at = now() where deal_id = ?", deal);

        signInAs(creator);
        update("update contract_terms set accepted_by_creator_at = now(), locked_at = now() where deal_id = ?", deal);
        update("update deals set state = 'ACTIVE', locked_version = 1, started_at = now() where id = ?", deal);

        assertThat(deliverables.findByDealIdInOrderByDealIdAscPositionAsc(List.of(deal)))
                .extracting(Deliverable::getPosition, Deliverable::getTitle, Deliverable::getType, Deliverable::getPlatform,
                        Deliverable::getDueDate, Deliverable::getState)
                .containsExactly(org.assertj.core.api.Assertions.tuple(1, "1 reel", DeliverableFormat.REEL, Platform.INSTAGRAM,
                        LocalDate.parse("2027-03-30"), DeliverableState.TODO));
    }

    @Test
    @DisplayName("NFR-03, FR-03: the two parties and an admin read a deal's deliverables; a third brand and a third creator read none")
    void onlyThePartiesAndAdminsRead() {
        UUID deal = lockedDeal();

        for (User reader : new User[] {brand, creator, admin}) {
            signInAs(reader);
            assertThat(deliverables.findByDealIdInOrderByDealIdAscPositionAsc(List.of(deal))).hasSize(1);
        }
        for (User stranger : new User[] {otherBrand, otherCreator}) {
            signInAs(stranger);
            assertThat(deliverables.findAll()).isEmpty();
        }
        clearSecurityContext();
        assertThat(deliverables.findAll()).isEmpty();
    }

    @Test
    @DisplayName("NFR-03: nobody but system code adds, changes or deletes a deliverable yet")
    void nobodyWrites() {
        UUID deal = lockedDeal();

        for (User user : new User[] {brand, creator, admin, otherBrand}) {
            signInAs(user);
            assertThat(update("update deliverables set state = 'APPROVED', approved_at = now() where deal_id = ?", deal)).isZero();
            assertThatThrownBy(() -> update(
                    "insert into deliverables (deal_id, position, title, type, platform, due_date) values (?, 2, 'Extra', 'REEL', 'INSTAGRAM', '2027-04-01')",
                    deal)).rootCause().hasMessageContaining("row-level security");
            assertThatThrownBy(() -> update("delete from deliverables where deal_id = ?", deal))
                    .rootCause().hasMessageContaining("permission denied");
        }
        asSystem("update deliverables set state = 'SUBMITTED', submitted_at = now() where deal_id = ?", deal);
    }
}
