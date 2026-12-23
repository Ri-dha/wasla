package iq.wasla.payments;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import iq.wasla.accounts.User;
import iq.wasla.common.rls.RlsContext;
import iq.wasla.deals.DealRlsSupport;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** NFR-03, FR-03, FR-19, FR-22, FR-26: row-level security on payments, their creation when a deal starts (V020) and their moves (V023). */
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
    @DisplayName("NFR-03: nobody but system code adds or deletes a payment; a stranger and an admin change none; what a payment asks for never changes")
    void nobodyAddsOrDeletes() {
        UUID deal = lockedDeal();

        for (User user : new User[] {brand, creator, admin, otherCreator}) {
            signInAs(user);
            assertThatThrownBy(() -> update(
                    "insert into payments (deal_id, sequence, amount, due_date, due_trigger) values (?, 3, 1, '2027-04-01', 'ON_DATE')",
                    deal)).rootCause().hasMessageContaining("row-level security");
            assertThatThrownBy(() -> update("delete from payments where deal_id = ?", deal))
                    .rootCause().hasMessageContaining("permission denied");
        }
        for (User outsider : new User[] {admin, otherBrand, otherCreator}) {
            signInAs(outsider);
            assertThat(update(MARK, deal)).isZero();
        }
        for (User party : new User[] {brand, creator}) {
            signInAs(party);
            assertThatThrownBy(() -> update("update payments set amount = 1 where deal_id = ?", deal))
                    .rootCause().hasMessageContaining("what a payment asks for cannot change");
            assertThatThrownBy(() -> update("update payments set due_date = '2028-01-01' where deal_id = ?", deal))
                    .rootCause().hasMessageContaining("what a payment asks for cannot change");
        }
    }

    @Test
    @DisplayName("FR-26, NFR-03: only the deal's brand marks a payment paid, setting nothing but the reference, receipt and time, and only the brand takes it back, which clears them")
    void brandMarksAndTakesBack() {
        UUID deal = lockedDeal();

        signInAs(creator);
        assertThatThrownBy(() -> update(MARK, deal)).rootCause().hasMessageContaining("a creator cannot move a payment from PENDING to MARKED_PAID");

        signInAs(brand);
        assertThatThrownBy(() -> update("update payments set state = 'CONFIRMED', confirmed_at = now(), marked_paid_at = now() where deal_id = ?", deal))
                .rootCause().hasMessageContaining("a brand cannot move a payment from PENDING to CONFIRMED");
        assertThatThrownBy(() -> update("update payments set state = 'MARKED_PAID' where deal_id = ?", deal))
                .rootCause().hasMessageContaining("payments_marked_at_set");
        assertThatThrownBy(() -> update(MARK.replace("marked_paid_at = now()", "marked_paid_at = now(), created_at = now()"), deal))
                .rootCause().hasMessageContaining("marking paid sets the reference");
        assertThatThrownBy(() -> update(MARK.replace("'TRX-1'", "'" + "x".repeat(121) + "'"), deal))
                .rootCause().hasMessageContaining("payments_reference_length");
        assertThat(update(MARK, deal)).isEqualTo(2);
        assertThatThrownBy(() -> update(MARK, deal)).rootCause().hasMessageContaining("a brand cannot move a payment from MARKED_PAID to MARKED_PAID");
        assertThatThrownBy(() -> update("update payments set state = 'CONFIRMED', confirmed_at = now() where deal_id = ?", deal))
                .rootCause().hasMessageContaining("a brand cannot move a payment from MARKED_PAID to CONFIRMED");
        assertThatThrownBy(() -> update("update payments set state = 'PENDING' where deal_id = ?", deal))
                .rootCause().hasMessageContaining("payments_pending_is_bare");
        assertThatThrownBy(() -> update(TAKE_BACK.replace("marked_paid_at = null", "marked_paid_at = null, not_received_note = 'mine'"), deal))
                .rootCause().hasMessageContaining("taking a payment back clears");
        assertThat(update(TAKE_BACK, deal)).isEqualTo(2);
        assertThat(update(MARK, deal)).isEqualTo(2);
    }

    @Test
    @DisplayName("FR-26, NFR-03: only the deal's creator confirms a marked payment or reports it as not received with a note; marking again clears the note")
    void creatorConfirmsOrReports() {
        UUID deal = lockedDeal();
        String confirm = "update payments set state = 'CONFIRMED', confirmed_at = now() where deal_id = ? and sequence = 1";
        String report = "update payments set state = 'PENDING', reference = null, receipt_file_id = null, marked_paid_at = null, not_received_note = ? where deal_id = ? and sequence = 2";

        signInAs(creator);
        assertThatThrownBy(() -> update(confirm, deal)).rootCause().hasMessageContaining("a creator cannot move a payment from PENDING to CONFIRMED");
        signInAs(brand);
        update(MARK, deal);

        signInAs(creator);
        assertThatThrownBy(() -> update(confirm.replace("confirmed_at = now()", "confirmed_at = now(), reference = 'mine'"), deal))
                .rootCause().hasMessageContaining("confirming sets the time");
        assertThatThrownBy(() -> update("update payments set state = 'CONFIRMED' where deal_id = ?", deal))
                .rootCause().hasMessageContaining("payments_confirmed_at_set");
        assertThatThrownBy(() -> update(report, null, deal)).rootCause().hasMessageContaining("reporting a payment as not received sets the note");
        assertThatThrownBy(() -> update(report, "x".repeat(501), deal)).rootCause().hasMessageContaining("payments_note_length");
        assertThat(update(confirm, deal)).isOne();
        assertThat(update(report, "Nothing arrived", deal)).isOne();

        signInAs(brand);
        assertThatThrownBy(() -> update(MARK.replace("where deal_id = ?", ", not_received_note = 'Nothing arrived' where deal_id = ? and sequence = 2"), deal))
                .rootCause().hasMessageContaining("payments_note_only_pending");
        assertThat(update(MARK.replace("where deal_id = ?", ", not_received_note = null where deal_id = ? and sequence = 2"), deal)).isOne();
    }

    @Test
    @DisplayName("FR-26, NFR-03: a confirmed payment refuses any change, from its parties and from system code")
    void confirmedNeverChanges() {
        UUID deal = lockedDeal();
        asSystem("update payments set state = 'CONFIRMED', marked_paid_at = now(), confirmed_at = now() where deal_id = ?", deal);

        for (User party : new User[] {brand, creator}) {
            signInAs(party);
            assertThatThrownBy(() -> update(TAKE_BACK, deal)).rootCause().hasMessageContaining("a confirmed payment never changes");
            assertThatThrownBy(() -> update("update payments set reference = 'later' where deal_id = ?", deal))
                    .rootCause().hasMessageContaining("a confirmed payment never changes");
        }
        clearSecurityContext();
        assertThatThrownBy(() -> asSystem(TAKE_BACK.replace("marked_paid_at = null", "marked_paid_at = null, confirmed_at = null"), deal))
                .rootCause().hasMessageContaining("a confirmed payment never changes");
    }

    @Test
    @DisplayName("FR-26: a payment moves only while its deal is active or in review")
    void onlyWhileTheDealRuns() {
        UUID deal = lockedDeal();
        asSystem("update deals set state = 'DISPUTED' where id = ?", deal);

        signInAs(brand);
        assertThatThrownBy(() -> update(MARK, deal)).rootCause().hasMessageContaining("only while its deal is active or in review");
        asSystem("update deals set state = 'IN_REVIEW' where id = ?", deal);
        assertThat(update(MARK, deal)).isEqualTo(2);
    }

    @Test
    @DisplayName("FR-22, NFR-03: a party cannot complete a deal directly, even with everything approved and confirmed; system code does, from active, with the time")
    void onlyTheSystemCompletesADeal() {
        UUID deal = lockedDeal();
        asSystem("update deliverables set state = 'APPROVED', post_url = 'https://www.instagram.com/reel/abc', submitted_at = now(), approved_at = now() where deal_id = ?", deal);
        asSystem("update payments set state = 'CONFIRMED', marked_paid_at = now(), confirmed_at = now() where deal_id = ?", deal);
        String complete = "update deals set state = 'COMPLETED', completed_at = now() where id = ?";

        for (User user : new User[] {brand, creator}) {
            signInAs(user);
            assertThatThrownBy(() -> update(complete, deal)).rootCause().hasMessageContaining("only the system completes a deal");
        }
        signInAs(admin);
        assertThat(update(complete, deal)).isZero();
        clearSecurityContext();
        assertThatThrownBy(() -> asSystem("update deals set state = 'COMPLETED' where id = ?", deal))
                .rootCause().hasMessageContaining("a deal completes from active, with its completion time");
        asSystem("update deals set state = 'IN_REVIEW' where id = ?", deal);
        assertThatThrownBy(() -> asSystem(complete, deal)).rootCause().hasMessageContaining("a deal completes from active");
        asSystem("update deals set state = 'ACTIVE' where id = ?", deal);
        asSystem(complete, deal);
    }

    @Test
    @DisplayName("FR-03, NFR-03: a receipt is a file its brand uploaded for that; the deal's creator and admins read it while the payment holds it, nobody else does")
    void receiptIsReadByThePartiesOnly() {
        UUID deal = lockedDeal();
        UUID receipt = file(brand, "PAYMENT_RECEIPT");
        UUID logo = file(brand, "LOGO");
        UUID foreign = file(otherBrand, "PAYMENT_RECEIPT");
        String attach = MARK.replace("where deal_id = ?", ", receipt_file_id = ? where deal_id = ? and sequence = 1");

        signInAs(creator);
        assertThat(readsFile(receipt)).isFalse();
        signInAs(brand);
        for (UUID refused : new UUID[] {logo, foreign}) {
            assertThatThrownBy(() -> update(attach, refused, deal)).rootCause().hasMessageContaining("a receipt is a file its brand uploaded");
        }
        assertThat(update(attach, receipt, deal)).isOne();

        for (User reader : new User[] {brand, creator, admin}) {
            signInAs(reader);
            assertThat(readsFile(receipt)).isTrue();
        }
        for (User stranger : new User[] {otherBrand, otherCreator}) {
            signInAs(stranger);
            assertThat(readsFile(receipt)).isFalse();
        }
        clearSecurityContext();
        assertThat(readsFile(receipt)).isFalse();

        signInAs(brand);
        update(TAKE_BACK + " and sequence = 1", deal);
        signInAs(creator);
        assertThat(readsFile(receipt)).isFalse();
        assertThat(readsFile(logo)).isFalse();
    }

    @AfterEach
    void deleteFiles() {
        asSystem("delete from files where owner_id in (?, ?)", brand.getId(), otherBrand.getId());
    }

    private static final String MARK = "update payments set state = 'MARKED_PAID', reference = 'TRX-1', marked_paid_at = now() where deal_id = ?";
    private static final String TAKE_BACK = "update payments set state = 'PENDING', reference = null, receipt_file_id = null, marked_paid_at = null where deal_id = ?";

    private UUID file(User owner, String purpose) {
        return RlsContext.asSystem(tx, () -> jdbc.queryForObject("""
                insert into files (owner_id, purpose, object_key, original_name, content_type, size_bytes)
                values (?, ?, ?, 'receipt.pdf', 'application/pdf', 10) returning id
                """, UUID.class, owner.getId(), purpose, "test/" + UUID.randomUUID()));
    }

    private boolean readsFile(UUID fileId) {
        return count("select count(*) from files where id = ?", fileId) == 1;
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
