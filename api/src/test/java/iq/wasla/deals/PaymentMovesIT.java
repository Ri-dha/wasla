package iq.wasla.deals;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.UUID;

import iq.wasla.common.audit.AuditLog;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** PRD P1, P2, FR-03, FR-25, FR-26: the brand marks a payment paid and may take it back; the creator confirms it or reports it (THE-20 PY-02). */
class PaymentMovesIT extends DealsIntegrationTest {

    static final byte[] PDF = "%PDF-1.7 receipt".getBytes();

    @Test
    @DisplayName("FR-26: the brand marks a payment paid with nothing else, whatever its trigger or due date; both sides see what they may do next")
    void markPaidWithNothing() throws Exception {
        Account brand = approved("BRAND", "Zain Cafe");
        Account creator = approved("CREATOR", "Ali Eats");
        String dealId = activeDeal(brand, creator);
        String afterApproval = payment(dealId, 2);

        deal(brand, dealId).andExpect(jsonPath("$.payments[1].trigger").value("after_approval"))
                .andExpect(jsonPath("$.payments[1].can.markPaid").value(true))
                .andExpect(jsonPath("$.payments[1].can.unmark").value(false))
                .andExpect(jsonPath("$.payments[1].autoConfirmsOn").value(nullValue()));
        deal(creator, dealId).andExpect(jsonPath("$.payments[1].can.markPaid").value(false))
                .andExpect(jsonPath("$.payments[1].can.confirm").value(false));

        markPaid(brand, afterApproval).andExpect(status().isOk())
                .andExpect(jsonPath("$.state").value("marked_paid"))
                .andExpect(jsonPath("$.reference").value(nullValue()))
                .andExpect(jsonPath("$.receipt").value(nullValue()))
                .andExpect(jsonPath("$.markedPaidAt").isNotEmpty())
                .andExpect(jsonPath("$.autoConfirmsOn").value(TODAY.plusDays(14).toString()))
                .andExpect(jsonPath("$.can.markPaid").value(false))
                .andExpect(jsonPath("$.can.unmark").value(true));

        deal(creator, dealId).andExpect(jsonPath("$.payments[1].state").value("marked_paid"))
                .andExpect(jsonPath("$.payments[1].can.confirm").value(true))
                .andExpect(jsonPath("$.payments[1].can.reportNotReceived").value(true))
                .andExpect(jsonPath("$.payments[1].can.unmark").value(false))
                .andExpect(jsonPath("$.nextStep").value("confirm_payment"))
                .andExpect(jsonPath("$.totals.markedPaid").value(125_000))
                .andExpect(jsonPath("$.totals.owed").value(125_000));
        deal(new Account("", adminAuth()), dealId).andExpect(jsonPath("$.payments[1].state").value("marked_paid"))
                .andExpect(jsonPath("$.payments[1].can.unmark").value(false))
                .andExpect(jsonPath("$.payments[1].can.confirm").value(false));
        refused(markPaid(brand, afterApproval), 409, "invalid_state");
    }

    @Test
    @DisplayName("FR-26, FR-03, NFR-03: a reference of up to 120 characters and a receipt the brand uploaded for that; the deal's two parties and an admin read the receipt, nobody else")
    void markPaidWithReferenceAndReceipt() throws Exception {
        Account brand = approved("BRAND", "Zain Cafe");
        Account creator = approved("CREATOR", "Ali Eats");
        Account otherBrand = approved("BRAND", "Dijla Books");
        String dealId = activeDeal(brand, creator);
        String id = payment(dealId, 1);

        refused(markPaid(brand, id, "x".repeat(121), null), 400, "validation_failed");
        markPaid(brand, id, "x".repeat(121), null).andExpect(jsonPath("$.fields.reference").isNotEmpty());
        refused(markPaid(brand, id, null, uploaded(otherBrand, "PAYMENT_RECEIPT")), 400, "file_not_allowed");
        refused(markPaid(brand, id, null, uploaded(brand, "LOGO")), 400, "file_not_allowed");
        refused(markPaid(brand, id, null, "not-a-file"), 400, "file_not_allowed");
        assertThat(paymentState(id)).isEqualTo("PENDING");

        String receipt = com.jayway.jsonpath.JsonPath.read(upload(brand, PDF, "PAYMENT_RECEIPT").andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString(), "$.id");
        refused(file(creator, receipt), 404, "file_not_found");
        markPaid(brand, id, "  ZC-2027-0088  ", receipt).andExpect(status().isOk())
                .andExpect(jsonPath("$.reference").value("ZC-2027-0088"))
                .andExpect(jsonPath("$.receipt.id").value(receipt))
                .andExpect(jsonPath("$.receipt.contentType").value("application/pdf"))
                .andExpect(jsonPath("$.receipt.url").value("/api/v1/files/" + receipt));

        for (Account reader : new Account[] {brand, creator, new Account("", adminAuth())}) {
            deal(reader, dealId).andExpect(jsonPath("$.payments[0].receipt.id").value(receipt))
                    .andExpect(jsonPath("$.payments[0].reference").value("ZC-2027-0088"));
            file(reader, receipt).andExpect(status().isOk());
        }
        refused(file(otherBrand, receipt), 404, "file_not_found");
        refused(file(approved("CREATOR", "Sara Travels"), receipt), 404, "file_not_found");

        markPaid(brand, payment(dealId, 2), "x".repeat(120), null).andExpect(status().isOk());
    }

    @Test
    @DisplayName("FR-26: the creator confirms a marked payment, which is final; every move writes an audit row with who made it")
    void confirm() throws Exception {
        Account brand = approved("BRAND", "Zain Cafe");
        Account creator = approved("CREATOR", "Ali Eats");
        String dealId = activeDeal(brand, creator);
        String id = payment(dealId, 1);

        refused(confirm(creator, id), 409, "invalid_state");
        markPaid(brand, id, "ZC-1", null).andExpect(status().isOk());

        confirm(creator, id).andExpect(status().isOk())
                .andExpect(jsonPath("$.state").value("confirmed"))
                .andExpect(jsonPath("$.confirmedAt").isNotEmpty())
                .andExpect(jsonPath("$.reference").value("ZC-1"))
                .andExpect(jsonPath("$.autoConfirmsOn").value(nullValue()))
                .andExpect(jsonPath("$.can.confirm").value(false))
                .andExpect(jsonPath("$.can.reportNotReceived").value(false));

        refused(confirm(creator, id), 409, "invalid_state");
        refused(notReceived(creator, id, "Too late"), 409, "invalid_state");
        refused(unmark(brand, id), 409, "invalid_state");
        refused(markPaid(brand, id), 409, "invalid_state");
        deal(brand, dealId).andExpect(jsonPath("$.payments[0].state").value("confirmed"))
                .andExpect(jsonPath("$.payments[0].can.unmark").value(false))
                .andExpect(jsonPath("$.totals.confirmed").value(125_000))
                .andExpect(jsonPath("$.deal.state").value("active"));

        List<AuditLog> rows = audit("payment", id);
        assertThat(rows).extracting(AuditLog::getAction, AuditLog::getFromState, AuditLog::getToState, AuditLog::getActorId)
                .containsExactly(tuple("marked_paid", "PENDING", "MARKED_PAID", UUID.fromString(brand.id())),
                        tuple("confirmed", "MARKED_PAID", "CONFIRMED", UUID.fromString(creator.id())));
    }

    @Test
    @DisplayName("FR-26: until the creator confirms, the brand takes a marked payment back: pending again, the reference and receipt cleared and the receipt closed to the creator")
    void takeBack() throws Exception {
        Account brand = approved("BRAND", "Zain Cafe");
        Account creator = approved("CREATOR", "Ali Eats");
        String dealId = activeDeal(brand, creator);
        String id = payment(dealId, 1);
        String receipt = uploaded(brand, "PAYMENT_RECEIPT");

        refused(unmark(brand, id), 409, "invalid_state");
        markPaid(brand, id, "ZC-1", receipt).andExpect(status().isOk());
        file(creator, receipt).andExpect(status().isOk());

        unmark(brand, id).andExpect(status().isOk())
                .andExpect(jsonPath("$.state").value("pending"))
                .andExpect(jsonPath("$.reference").value(nullValue()))
                .andExpect(jsonPath("$.receipt").value(nullValue()))
                .andExpect(jsonPath("$.markedPaidAt").value(nullValue()))
                .andExpect(jsonPath("$.autoConfirmsOn").value(nullValue()))
                .andExpect(jsonPath("$.can.markPaid").value(true));

        refused(file(creator, receipt), 404, "file_not_found");
        refused(confirm(creator, id), 409, "invalid_state");
        markPaid(brand, id, null, receipt).andExpect(status().isOk()).andExpect(jsonPath("$.receipt.id").value(receipt));
        assertThat(audit("payment", id)).extracting(AuditLog::getAction, AuditLog::getFromState, AuditLog::getToState)
                .containsExactly(tuple("marked_paid", "PENDING", "MARKED_PAID"), tuple("unmarked", "MARKED_PAID", "PENDING"),
                        tuple("marked_paid", "PENDING", "MARKED_PAID"));
    }

    @Test
    @DisplayName("FR-26: the creator reports a marked payment as not received with a note of up to 500 characters; the brand reads the note until it marks the payment paid again")
    void notReceived() throws Exception {
        Account brand = approved("BRAND", "Zain Cafe");
        Account creator = approved("CREATOR", "Ali Eats");
        String dealId = activeDeal(brand, creator);
        String id = payment(dealId, 1);

        refused(notReceived(creator, id, "Nothing arrived"), 409, "invalid_state");
        markPaid(brand, id, "ZC-1", uploaded(brand, "PAYMENT_RECEIPT")).andExpect(status().isOk());
        for (String note : new String[] {null, "", "   ", "x".repeat(501)}) {
            refused(notReceived(creator, id, note), 400, "validation_failed");
        }
        notReceived(creator, id, "").andExpect(jsonPath("$.fields.note").isNotEmpty());
        assertThat(paymentState(id)).isEqualTo("MARKED_PAID");

        notReceived(creator, id, "Nothing arrived on ZainCash").andExpect(status().isOk())
                .andExpect(jsonPath("$.state").value("pending"))
                .andExpect(jsonPath("$.notReceivedNote").value("Nothing arrived on ZainCash"))
                .andExpect(jsonPath("$.reference").value(nullValue()))
                .andExpect(jsonPath("$.receipt").value(nullValue()))
                .andExpect(jsonPath("$.can.confirm").value(false));

        deal(brand, dealId).andExpect(jsonPath("$.payments[0].notReceivedNote").value("Nothing arrived on ZainCash"))
                .andExpect(jsonPath("$.payments[0].can.markPaid").value(true))
                .andExpect(jsonPath("$.nextStep").value("waiting_for_creator"));
        markPaid(brand, id, "ZC-2", null).andExpect(status().isOk())
                .andExpect(jsonPath("$.notReceivedNote").value(nullValue()))
                .andExpect(jsonPath("$.reference").value("ZC-2"));
        notReceived(creator, id, "x".repeat(500)).andExpect(status().isOk());

        List<AuditLog> rows = audit("payment", id);
        assertThat(rows).extracting(AuditLog::getAction, AuditLog::getFromState, AuditLog::getToState)
                .containsExactly(tuple("marked_paid", "PENDING", "MARKED_PAID"), tuple("not_received", "MARKED_PAID", "PENDING"),
                        tuple("marked_paid", "PENDING", "MARKED_PAID"), tuple("not_received", "MARKED_PAID", "PENDING"));
        assertThat(rows.get(1).getActorId()).hasToString(creator.id());
    }

    @Test
    @DisplayName("FR-26, FR-03: only the deal's brand marks and takes back, only its creator confirms and reports: a stranger gets 404, the other side and an admin 403, a signed-out request 401")
    void onlyTheRightParty() throws Exception {
        Account brand = approved("BRAND", "Zain Cafe");
        Account creator = approved("CREATOR", "Ali Eats");
        Account otherBrand = approved("BRAND", "Dijla Books");
        Account otherCreator = approved("CREATOR", "Sara Travels");
        Account admin = new Account("", adminAuth());
        String dealId = activeDeal(brand, creator);
        String id = payment(dealId, 1);

        refused(markPaid(otherBrand, id), 404, "payment_not_found");
        refused(markPaid(brand, UUID.randomUUID().toString()), 404, "payment_not_found");
        refused(markPaid(brand, "not-an-id"), 404, "payment_not_found");
        for (Account refused : new Account[] {creator, otherCreator, admin}) {
            markPaid(refused, id).andExpect(status().isForbidden());
        }
        mvc.perform(post("/api/v1/payments/" + id + "/mark-paid")).andExpect(status().isUnauthorized());
        assertThat(paymentState(id)).isEqualTo("PENDING");

        markPaid(brand, id).andExpect(status().isOk());
        refused(unmark(otherBrand, id), 404, "payment_not_found");
        refused(confirm(otherCreator, id), 404, "payment_not_found");
        refused(notReceived(otherCreator, id, "Mine?"), 404, "payment_not_found");
        for (Account refused : new Account[] {brand, otherBrand, admin}) {
            confirm(refused, id).andExpect(status().isForbidden());
            notReceived(refused, id, "No").andExpect(status().isForbidden());
        }
        for (Account refused : new Account[] {creator, admin}) {
            unmark(refused, id).andExpect(status().isForbidden());
        }
        assertThat(paymentState(id)).isEqualTo("MARKED_PAID");
        assertThat(audit("payment", id)).hasSize(1);
    }

    @Test
    @DisplayName("FR-26: a payment moves while its deal is active or in review, and not once the deal is disputed: 409 invalid_state")
    void onlyWhileTheDealRuns() throws Exception {
        Account brand = approved("BRAND", "Zain Cafe");
        Account creator = approved("CREATOR", "Ali Eats");
        String dealId = activeDeal(brand, creator);
        submit(creator, deliverable(dealId, 1)).andExpect(status().isOk());
        assertThat(dealState(dealId)).isEqualTo("IN_REVIEW");

        markPaid(brand, payment(dealId, 1)).andExpect(status().isOk());
        confirm(creator, payment(dealId, 1)).andExpect(status().isOk());
        markPaid(brand, payment(dealId, 2)).andExpect(status().isOk());

        asSystem("update deals set state = 'DISPUTED' where id = ?::uuid", dealId);
        refused(confirm(creator, payment(dealId, 2)), 409, "invalid_state");
        refused(notReceived(creator, payment(dealId, 2), "No"), 409, "invalid_state");
        refused(unmark(brand, payment(dealId, 2)), 409, "invalid_state");
        deal(creator, dealId).andExpect(jsonPath("$.payments[1].can.confirm").value(false))
                .andExpect(jsonPath("$.payments[1].autoConfirmsOn").value(nullValue()));
        assertThat(paymentState(payment(dealId, 2))).isEqualTo("MARKED_PAID");
    }
}
