package iq.wasla.deals;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import iq.wasla.accounts.User;
import iq.wasla.payments.PaymentTrigger;
import iq.wasla.profiles.DeliverableFormat;
import iq.wasla.profiles.Platform;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** NFR-03, FR-03, FR-18, FR-19: row-level security and the database rules on contract terms (V018). */
class ContractTermsRlsIT extends DealRlsSupport {

    private static final String BRAND_EDIT = ADD_TERMS.formatted("now()", "null");
    private static final String CREATOR_EDIT = ADD_TERMS.formatted("null", "now()");

    @Autowired
    ContractTermsRepository terms;

    @Test
    @DisplayName("NFR-03, FR-03: the two parties and an admin read a deal's terms; a third brand and a third creator read none")
    void onlyThePartiesAndAdminsRead() {
        UUID deal = deal();
        firstTerms(deal);

        for (User reader : new User[] {brand, creator, admin}) {
            signInAs(reader);
            assertThat(terms.findByDealIdOrderByVersionDesc(deal)).hasSize(1);
        }
        for (User stranger : new User[] {otherBrand, otherCreator}) {
            signInAs(stranger);
            assertThat(terms.findAll()).isEmpty();
            assertThat(update("update contract_terms set accepted_by_brand_at = now() where deal_id = ?", deal)).isZero();
            // The stranger sees no version, so theirs would be the first.
            assertThatThrownBy(() -> update(BRAND_EDIT, deal, 1, DELIVERABLES, PAYMENTS, "BRAND", stranger.getId()))
                    .rootCause().hasMessageContaining("only the deal's brand or creator may add terms");
        }
        clearSecurityContext();
        assertThat(terms.findAll()).isEmpty();
    }

    @Test
    @DisplayName("FR-19: a locked version never changes, for a party, an admin or system code, and nobody deletes one")
    void lockedTermsNeverChange() {
        UUID deal = lockedDeal();

        for (String change : new String[] {"price = 1", "locked_at = null", "accepted_by_brand_at = now()", "revisions = 5",
                "deliverables = '[]'::jsonb", "updated_at = now()"}) {
            for (User party : new User[] {brand, creator}) {
                signInAs(party);
                assertThatThrownBy(() -> update("update contract_terms set " + change + " where deal_id = ?", deal))
                        .rootCause().hasMessageContaining("locked terms never change");
            }
            assertThatThrownBy(() -> asSystem("update contract_terms set " + change + " where deal_id = ?", deal))
                    .rootCause().hasMessageContaining("locked terms never change");
        }
        signInAs(admin);
        assertThat(update("update contract_terms set price = 1 where deal_id = ?", deal)).isZero();
        signInAs(brand);
        assertThatThrownBy(() -> update("delete from contract_terms where deal_id = ?", deal))
                .rootCause().hasMessageContaining("permission denied");
        assertThatThrownBy(() -> update(BRAND_EDIT, deal, 2, DELIVERABLES, PAYMENTS, "BRAND", brand.getId()))
                .rootCause().hasMessageContaining("while the deal is negotiating");
    }

    @Test
    @DisplayName("FR-18: the content of a draft version never changes either; an edit is a new version")
    void contentIsFixed() {
        UUID deal = deal();
        firstTerms(deal);

        signInAs(creator);
        for (String change : new String[] {"price = 1", "revisions = 5", "usage_rights = 'PAID_ADS_3M'",
                "payments = '[{\"amount\":1}]'::jsonb", "edited_by = 'CREATOR'", "version = 7"}) {
            assertThatThrownBy(() -> update("update contract_terms set " + change + " where deal_id = ?", deal))
                    .rootCause().hasMessageContaining("content never changes");
        }
        assertThatThrownBy(() -> asSystem("update contract_terms set price = 1 where deal_id = ?", deal))
                .rootCause().hasMessageContaining("content never changes");
    }

    @Test
    @DisplayName("FR-18: a party adds the next version only, accepted by itself and nobody else, while the deal is negotiating")
    void partiesAddOnlyTheirOwnNextVersion() {
        UUID deal = deal();
        firstTerms(deal);

        signInAs(brand);
        assertThatThrownBy(() -> update(BRAND_EDIT, deal, 3, DELIVERABLES, PAYMENTS, "BRAND", brand.getId()))
                .rootCause().hasMessageContaining("numbered one after another");
        assertThatThrownBy(() -> update(BRAND_EDIT, deal, 1, DELIVERABLES, PAYMENTS, "BRAND", brand.getId()))
                .rootCause().hasMessageContaining("numbered one after another");
        assertThatThrownBy(() -> update(CREATOR_EDIT, deal, 2, DELIVERABLES, PAYMENTS, "BRAND", brand.getId()))
                .rootCause().hasMessageContaining("accepted by its editor and nobody else");
        assertThatThrownBy(() -> update(ADD_TERMS.formatted("now()", "now()"), deal, 2, DELIVERABLES, PAYMENTS, "BRAND", brand.getId()))
                .rootCause().hasMessageContaining("accepted by its editor and nobody else");
        assertThatThrownBy(() -> update(BRAND_EDIT, deal, 2, DELIVERABLES, PAYMENTS, "CREATOR", brand.getId()))
                .rootCause().hasMessageContaining("accepted by its editor and nobody else");
        assertThatThrownBy(() -> update(BRAND_EDIT, deal, 2, DELIVERABLES, PAYMENTS, "BRAND", creator.getId()))
                .rootCause().hasMessageContaining("accepted by its editor and nobody else");
        assertThatThrownBy(() -> update(ADD_TERMS.formatted("null", "null"), deal, 2, DELIVERABLES, PAYMENTS, "SYSTEM", null))
                .rootCause().hasMessageContaining("accepted by its editor and nobody else");
        assertThat(update(BRAND_EDIT, deal, 2, DELIVERABLES, PAYMENTS, "BRAND", brand.getId())).isOne();
        assertThat(update("update deals set current_version = 2 where id = ?", deal)).isOne();

        signInAs(creator);
        assertThatThrownBy(() -> update(BRAND_EDIT, deal, 3, DELIVERABLES, PAYMENTS, "CREATOR", creator.getId()))
                .rootCause().hasMessageContaining("accepted by its editor and nobody else");
        assertThat(update(CREATOR_EDIT, deal, 3, DELIVERABLES, PAYMENTS, "CREATOR", creator.getId())).isOne();

        signInAs(admin);
        assertThatThrownBy(() -> update(BRAND_EDIT, deal, 4, DELIVERABLES, PAYMENTS, "BRAND", admin.getId()))
                .rootCause().hasMessageContaining("only the deal's brand or creator may add terms");

        asSystem("update deals set state = 'CANCELLED', cancelled_at = now() where id = ?", deal);
        signInAs(brand);
        assertThatThrownBy(() -> update(BRAND_EDIT, deal, 4, DELIVERABLES, PAYMENTS, "BRAND", brand.getId()))
                .rootCause().hasMessageContaining("while the deal is negotiating");
    }

    @Test
    @DisplayName("FR-17: a party adds version 1 only as the system's draft, accepted by nobody")
    void firstVersionIsTheSystemsDraft() {
        UUID deal = deal();

        signInAs(brand);
        assertThatThrownBy(() -> update(BRAND_EDIT, deal, 1, DELIVERABLES, PAYMENTS, "BRAND", brand.getId()))
                .rootCause().hasMessageContaining("the first terms are the system's draft");
        assertThatThrownBy(() -> update(BRAND_EDIT, deal, 1, DELIVERABLES, PAYMENTS, "SYSTEM", null))
                .rootCause().hasMessageContaining("the first terms are the system's draft");
        assertThat(update(ADD_TERMS.formatted("null", "null"), deal, 1, DELIVERABLES, PAYMENTS, "SYSTEM", null)).isOne();
    }

    @Test
    @DisplayName("FR-18, FR-19: a party sets only its own acceptance, once, on the newest version of a negotiating deal")
    void partiesAcceptOnlyForThemselves() {
        UUID deal = deal();
        firstTerms(deal);

        signInAs(brand);
        assertThatThrownBy(() -> update("update contract_terms set accepted_by_creator_at = now() where deal_id = ?", deal))
                .rootCause().hasMessageContaining("a party sets only its own acceptance");
        assertThatThrownBy(() -> update(
                "update contract_terms set accepted_by_brand_at = now(), accepted_by_creator_at = now(), locked_at = now() where deal_id = ?", deal))
                .rootCause().hasMessageContaining("a party sets only its own acceptance");
        assertThatThrownBy(() -> update("update contract_terms set accepted_by_brand_at = now(), locked_at = now() where deal_id = ?", deal))
                .rootCause().hasMessageContaining("contract_terms_locked_when_both_accepted");
        assertThat(update("update contract_terms set accepted_by_brand_at = now() where deal_id = ?", deal)).isOne();
        for (String again : new String[] {"null", "now() + interval '1 hour'"}) {
            assertThatThrownBy(() -> update("update contract_terms set accepted_by_brand_at = " + again + " where deal_id = ?", deal))
                    .rootCause().hasMessageContaining("a party sets only its own acceptance");
        }

        signInAs(creator);
        assertThatThrownBy(() -> update("update contract_terms set accepted_by_brand_at = null where deal_id = ?", deal))
                .rootCause().hasMessageContaining("a party sets only its own acceptance");
        assertThatThrownBy(() -> update("update contract_terms set accepted_by_creator_at = now() where deal_id = ?", deal))
                .rootCause().hasMessageContaining("contract_terms_locked_when_both_accepted");
        assertThat(update(CREATOR_EDIT, deal, 2, DELIVERABLES, PAYMENTS, "CREATOR", creator.getId())).isOne();
        assertThat(update("update deals set current_version = 2 where id = ?", deal)).isOne();

        signInAs(brand);
        assertThatThrownBy(() -> update(
                "update contract_terms set accepted_by_brand_at = now() where deal_id = ? and version = 1", deal))
                .rootCause().hasMessageContaining("only the newest terms of a negotiating deal are accepted");

        asSystem("update deals set state = 'CANCELLED', cancelled_at = now() where id = ?", deal);
        assertThatThrownBy(() -> update(
                "update contract_terms set accepted_by_brand_at = now(), locked_at = now() where deal_id = ? and version = 2", deal))
                .rootCause().hasMessageContaining("only the newest terms of a negotiating deal are accepted");
    }

    @Test
    @DisplayName("FR-19: a party starts a deal only on terms both sides accepted, and points it only at a version that exists")
    void dealStartsOnlyOnLockedTerms() {
        UUID deal = deal();
        firstTerms(deal);
        String start = "update deals set state = 'ACTIVE', locked_version = current_version, started_at = now() where id = ?";

        signInAs(brand);
        assertThatThrownBy(() -> update("update deals set current_version = 2 where id = ?", deal))
                .rootCause().hasMessageContaining("a deal's terms version must exist");
        assertThatThrownBy(() -> update(start, deal))
                .rootCause().hasMessageContaining("a deal starts only when both sides accepted its newest terms");
        assertThat(update("update contract_terms set accepted_by_brand_at = now() where deal_id = ?", deal)).isOne();
        assertThatThrownBy(() -> update(start, deal))
                .rootCause().hasMessageContaining("a deal starts only when both sides accepted its newest terms");

        signInAs(creator);
        assertThat(update("update contract_terms set accepted_by_creator_at = now(), locked_at = now() where deal_id = ?", deal)).isOne();
        assertThat(update(start, deal)).isOne();
        assertThatThrownBy(() -> update("update deals set state = 'CANCELLED', cancelled_at = now() where id = ?", deal))
                .rootCause().hasMessageContaining("a party cannot move a deal from ACTIVE to CANCELLED");
    }

    @Test
    @DisplayName("FR-18: the entity stores its deliverables and payments as JSON and reads them back")
    void entityRoundTrip() {
        UUID deal = deal();
        TermsContent content = new TermsContent(
                List.of(new TermsDeliverable("1 reel", DeliverableFormat.REEL, Platform.INSTAGRAM, LocalDate.parse("2027-03-30"))),
                250_001, 2, UsageRights.PAID_ADS_3M,
                List.of(new TermsPayment(PaymentTrigger.ON_START, 125_000, LocalDate.parse("2027-03-19")),
                        new TermsPayment(PaymentTrigger.AFTER_APPROVAL, 125_001, LocalDate.parse("2027-04-06"))));

        signInAs(brand);
        tx.executeWithoutResult(s -> terms.saveAndFlush(ContractTerms.firstDraft(deal, content)));

        ContractTerms stored = terms.findByDealIdAndVersion(deal, 1).orElseThrow();
        assertThat(stored.content()).isEqualTo(content);
        assertThat(stored.getEditedBy()).isEqualTo(TermsEditor.SYSTEM);
        String asJson = tx.execute(s -> jdbc.queryForObject(
                "select deliverables -> 0 ->> 'dueDate' || ' ' || (payments -> 1 ->> 'amount') || ' ' || (deliverables -> 0 ->> 'platform')"
                        + " from contract_terms where deal_id = ?", String.class, deal));
        assertThat(asJson).isEqualTo("2027-03-30 125001 instagram");
    }

    @Test
    @DisplayName("FR-18: the revisions, the price, the usage rights and non-empty lists are checked by the database")
    void databaseChecks() {
        UUID deal = deal();
        String add = "insert into contract_terms (deal_id, version, deliverables, payments, price, revisions, usage_rights, edited_by)"
                + " values (?, 1, ?::jsonb, ?::jsonb, ?, ?, ?, 'SYSTEM')";

        assertThatThrownBy(() -> asSystem(add, deal, "[]", PAYMENTS, 1, 1, "CREATOR_ONLY")).rootCause().hasMessageContaining("deliverables_check");
        assertThatThrownBy(() -> asSystem(add, deal, DELIVERABLES, "{}", 1, 1, "CREATOR_ONLY")).rootCause().hasMessageContaining("payments_check");
        assertThatThrownBy(() -> asSystem(add, deal, DELIVERABLES, PAYMENTS, 0, 1, "CREATOR_ONLY")).rootCause().hasMessageContaining("price_check");
        assertThatThrownBy(() -> asSystem(add, deal, DELIVERABLES, PAYMENTS, 1, 6, "CREATOR_ONLY")).rootCause().hasMessageContaining("revisions_check");
        assertThatThrownBy(() -> asSystem(add, deal, DELIVERABLES, PAYMENTS, 1, 1, "FOREVER")).rootCause().hasMessageContaining("usage_rights_check");
        asSystem(add, deal, DELIVERABLES, PAYMENTS, 1, 0, "CREATOR_ONLY");
        assertThatThrownBy(() -> asSystem(add, deal, DELIVERABLES, PAYMENTS, 1, 1, "CREATOR_ONLY"))
                .rootCause().hasMessageContaining("numbered one after another");
    }
}
