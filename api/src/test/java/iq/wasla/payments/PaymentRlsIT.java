package iq.wasla.payments;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import iq.wasla.accounts.User;
import iq.wasla.deals.DealRlsSupport;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** NFR-03, FR-03, FR-19: row-level security on payments and their creation when a deal starts (V020). */
class PaymentRlsIT extends DealRlsSupport {

    @Autowired
    PaymentRepository payments;

    @Test
    @DisplayName("FR-19: a deal that starts gets one pending payment per payment of its locked terms, and none before")
    void createdWhenTheDealStarts() {
        UUID deal = deal();
        firstTerms(deal);
        signInAs(creator);
        assertThat(payments.findByDealIdInOrderByDealIdAscSequenceAsc(List.of(deal))).isEmpty();
        update("update contract_terms set accepted_by_creator_at = now() where deal_id = ?", deal);

        signInAs(brand);
        update("update contract_terms set accepted_by_brand_at = now(), locked_at = now() where deal_id = ?", deal);
        update("update deals set state = 'ACTIVE', locked_version = 1, started_at = now() where id = ?", deal);

        assertThat(payments.findByDealIdInOrderByDealIdAscSequenceAsc(List.of(deal)))
                .extracting(Payment::getSequence, Payment::getAmount, Payment::getCurrency, Payment::getDueDate,
                        Payment::getState, Payment::getTrigger)
                .containsExactly(
                        tuple(1, 125_000L, "IQD", LocalDate.parse("2027-03-19"), PaymentState.PENDING, PaymentTrigger.ON_START),
                        tuple(2, 125_000L, "IQD", LocalDate.parse("2027-04-06"), PaymentState.PENDING, PaymentTrigger.AFTER_APPROVAL));
    }

    @Test
    @DisplayName("NFR-03, FR-03: the two parties and an admin read a deal's payments; a third brand and a third creator read none")
    void onlyThePartiesAndAdminsRead() {
        UUID deal = lockedDeal();

        for (User reader : new User[] {brand, creator, admin}) {
            signInAs(reader);
            assertThat(payments.findByDealIdInOrderByDealIdAscSequenceAsc(List.of(deal))).hasSize(2);
        }
        for (User stranger : new User[] {otherBrand, otherCreator}) {
            signInAs(stranger);
            assertThat(payments.findAll()).isEmpty();
        }
        clearSecurityContext();
        assertThat(payments.findAll()).isEmpty();
    }

    @Test
    @DisplayName("NFR-03: nobody but system code adds, changes or deletes a payment yet")
    void nobodyWrites() {
        UUID deal = lockedDeal();

        for (User user : new User[] {brand, creator, admin, otherCreator}) {
            signInAs(user);
            assertThat(update("update payments set state = 'CONFIRMED', confirmed_at = now() where deal_id = ?", deal)).isZero();
            assertThat(update("update payments set amount = 1 where deal_id = ?", deal)).isZero();
            assertThatThrownBy(() -> update(
                    "insert into payments (deal_id, sequence, amount, due_date, due_trigger) values (?, 3, 1, '2027-04-01', 'ON_DATE')",
                    deal)).rootCause().hasMessageContaining("row-level security");
            assertThatThrownBy(() -> update("delete from payments where deal_id = ?", deal))
                    .rootCause().hasMessageContaining("permission denied");
        }
        asSystem("update payments set state = 'MARKED_PAID', marked_paid_at = now() where deal_id = ? and sequence = 1", deal);
    }

    @Test
    @DisplayName("PRD P3: a pending payment is overdue from the day after its due date")
    void overdueIsWorkedOut() {
        UUID deal = lockedDeal();
        signInAs(brand);
        Payment first = payments.findByDealIdInOrderByDealIdAscSequenceAsc(List.of(deal)).get(0);

        assertThat(first.isOverdue(LocalDate.parse("2027-03-19"))).isFalse();
        assertThat(first.isOverdue(LocalDate.parse("2027-03-20"))).isTrue();
    }
}
