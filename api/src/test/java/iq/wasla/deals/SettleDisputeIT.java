package iq.wasla.deals;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Clock;
import java.time.LocalTime;
import java.time.ZoneOffset;

import iq.wasla.campaigns.CampaignRules;
import iq.wasla.common.audit.AuditLog;
import iq.wasla.notifications.NotificationReminderJob;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;

/** FR-24, FR-03, FR-09, PRD AD2: an admin settles a dispute (THE-23 AD-04). */
class SettleDisputeIT extends DealsIntegrationTest {

    private static final String NOTE = "The reel shows the product from second 12. Carry on as agreed.";

    @Autowired
    PaymentAutoConfirmJob autoConfirm;

    @Autowired
    NotificationReminderJob reminders;

    @Test
    @DisplayName("FR-24: back to work returns the deal to the state it had before the dispute; both sides are told and read the note, and nothing of its payments changes")
    void backToWork() throws Exception {
        Account brand = approved("BRAND", "Zain Cafe");
        Account creator = approved("CREATOR", "Ali Eats");
        Account admin = admin("Huda Admin");
        String dealId = activeDeal(brand, creator);
        submit(creator, deliverable(dealId, 1)).andExpect(status().isOk());
        raiseDispute(brand, dealId, REASON).andExpect(status().isOk());
        adminGet(admin, "deals/" + dealId).andExpect(status().isOk()).andExpect(jsonPath("$.can.settleDispute").value(true));

        settle(admin, dealId, "return_to_active", "  " + NOTE + " ").andExpect(status().isOk())
                .andExpect(jsonPath("$.deal.state").value("in_review"))
                .andExpect(jsonPath("$.viewerParty").doesNotExist())
                .andExpect(jsonPath("$.deal.dispute.outcome").value("return_to_active"))
                .andExpect(jsonPath("$.deal.dispute.adminNote").value(NOTE))
                .andExpect(jsonPath("$.deal.dispute.settledAt").isNotEmpty())
                .andExpect(jsonPath("$.deal.dispute.reason").value(REASON))
                .andExpect(jsonPath("$.can.settleDispute").value(false))
                .andExpect(jsonPath("$.payments[0].closedByAdminAt").doesNotExist());

        for (Account side : new Account[] {brand, creator}) {
            deal(side, dealId).andExpect(jsonPath("$.deal.state").value("in_review"))
                    .andExpect(jsonPath("$.deal.dispute.adminNote").value(NOTE))
                    .andExpect(jsonPath("$.can.raiseDispute").value(true));
            assertThat(noticeKinds(side.id(), dealId)).contains("dispute_settled");
            assertThat(one("""
                    select params ->> 'detail' from notifications where user_id = ?::uuid and deal_id = ?::uuid and kind = 'dispute_settled'
                    """, String.class, side.id(), dealId)).isEqualTo("return_to_active");
        }
        assertThat(noticeKinds(admin.id(), dealId)).doesNotContain("dispute_settled");
        messages(creator, dealId, "limit", "100").andExpect(status().isOk())
                .andExpect(jsonPath("$.messages[-1].system.event").value("dispute_settled"))
                .andExpect(jsonPath("$.messages[-1].system.params.outcome").value("return_to_active"))
                .andExpect(jsonPath("$.messages[-1].system.params.note").value(NOTE));
        assertThat(audit("deal", dealId)).extracting(AuditLog::getAction, AuditLog::getFromState, AuditLog::getToState,
                        row -> String.valueOf(row.getActorId()))
                .contains(tuple("dispute_settled_return_to_active", "DISPUTED", "IN_REVIEW", admin.id()));
        approve(brand, deliverable(dealId, 1)).andExpect(status().isOk());
        markPaid(brand, payment(dealId, 1)).andExpect(status().isOk());
    }

    @Test
    @DisplayName("FR-24, FR-09: completed is final; each payment not yet confirmed is closed as it stands, takes no action, sends no reminder and leaves the totals, and the campaign that waited on the deal completes")
    void completed() throws Exception {
        Account brand = approved("BRAND", "Zain Cafe");
        Account creator = approved("CREATOR", "Ali Eats");
        Account admin = admin("Huda Admin");
        String campaign = campaign(brand, new Spec());
        String dealId = dealBetween(brand, creator, campaign, 250_000);
        lock(brand, creator, dealId);
        pay(brand, creator, payment(dealId, 1));
        String marked = payment(dealId, 2);
        markPaid(brand, marked).andExpect(status().isOk());
        raiseDispute(creator, dealId, REASON).andExpect(status().isOk());
        asSystem("update campaigns set state = 'CLOSED', closed_at = now() where id = ?::uuid", campaign);
        long owedBefore = owed(creator);

        settle(admin, dealId, "complete", NOTE).andExpect(status().isOk())
                .andExpect(jsonPath("$.deal.state").value("completed"))
                .andExpect(jsonPath("$.deal.completedAt").isNotEmpty())
                .andExpect(jsonPath("$.deal.dispute.outcome").value("complete"))
                .andExpect(jsonPath("$.payments[0].state").value("confirmed"))
                .andExpect(jsonPath("$.payments[0].closedByAdminAt").doesNotExist())
                .andExpect(jsonPath("$.payments[1].state").value("marked_paid"))
                .andExpect(jsonPath("$.payments[1].closedByAdminAt").isNotEmpty())
                .andExpect(jsonPath("$.payments[1].autoConfirmsOn").doesNotExist())
                .andExpect(jsonPath("$.totals.confirmed").value(125_000))
                .andExpect(jsonPath("$.totals.markedPaid").value(0))
                .andExpect(jsonPath("$.totals.outstanding").value(0))
                .andExpect(jsonPath("$.deliverables[0].state").value("todo"));

        assertThat(campaignState(campaign)).isEqualTo("COMPLETED");
        assertThat(audit("payment", marked)).extracting(AuditLog::getAction, AuditLog::getFromState, AuditLog::getToState)
                .contains(tuple("closed_by_admin", "MARKED_PAID", "MARKED_PAID"));
        refused(confirm(creator, marked), 409, "invalid_state");
        refused(unmark(brand, marked), 409, "invalid_state");
        refused(send(brand, dealId, "After the end"), 409, "invalid_state");
        refused(raiseDispute(brand, dealId, REASON), 409, "invalid_state");
        refused(settle(admin, dealId, "cancel", NOTE), 409, "invalid_state");

        autoConfirm.confirmOverdue(at(40, "00:05"));
        reminders.remind(at(40, "09:00"));
        assertThat(paymentState(marked)).isEqualTo("MARKED_PAID");
        assertThat(noticeKinds(creator.id(), dealId)).doesNotContain("payment_confirm_soon", "payment_overdue", "deal_completed");

        assertThat(owed(creator)).isEqualTo(owedBefore - 125_000);
        payments(creator).andExpect(status().isOk())
                .andExpect(jsonPath("$.rows[?(@.payment.id == '%s')].payment.closedByAdminAt".formatted(marked)).isNotEmpty())
                .andExpect(jsonPath("$.rows[?(@.payment.id == '%s')].payment.state".formatted(marked)).value("marked_paid"))
                .andExpect(jsonPath("$.totals.markedPaid").value(0))
                .andExpect(jsonPath("$.totals.outstanding").value(0));
        mvc.perform(get("/api/v1/me/payments.csv").header(HttpHeaders.AUTHORIZATION, creator.auth()))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("marked_paid_closed")));
    }

    @Test
    @DisplayName("FR-24, FR-09: cancelled is final; pending and overdue payments are closed, the thread closes, and the campaign that waited on the deal completes")
    void cancelled() throws Exception {
        Account brand = approved("BRAND", "Zain Cafe");
        Account creator = approved("CREATOR", "Ali Eats");
        Account admin = admin("Huda Admin");
        String campaign = campaign(brand, new Spec());
        String dealId = dealBetween(brand, creator, campaign, 250_000);
        lock(brand, creator, dealId);
        asSystem("update campaigns set state = 'CLOSED', closed_at = now() where id = ?::uuid", campaign);
        raiseDispute(brand, dealId, REASON).andExpect(status().isOk());
        long owedBefore = owed(brand);

        settle(admin, dealId, "cancel", NOTE).andExpect(status().isOk())
                .andExpect(jsonPath("$.deal.state").value("cancelled"))
                .andExpect(jsonPath("$.deal.cancelledAt").isNotEmpty())
                .andExpect(jsonPath("$.deal.dispute.outcome").value("cancel"))
                .andExpect(jsonPath("$.nextStep").value("cancelled"))
                .andExpect(jsonPath("$.payments[0].state").value("pending"))
                .andExpect(jsonPath("$.payments[0].closedByAdminAt").isNotEmpty())
                .andExpect(jsonPath("$.payments[1].closedByAdminAt").isNotEmpty())
                .andExpect(jsonPath("$.totals.owed").value(0))
                .andExpect(jsonPath("$.totals.overdue").value(0));

        assertThat(campaignState(campaign)).isEqualTo("COMPLETED");
        assertThat(owed(brand)).isEqualTo(owedBefore - 250_000);
        refused(markPaid(brand, payment(dealId, 1)), 409, "invalid_state");
        refused(send(creator, dealId, "After the end"), 409, "invalid_state");
        assertThat(systemEvents(creator, dealId)).endsWith("dispute_raised", "dispute_settled").doesNotContain("deal_cancelled");
        assertThat(noticeKinds(creator.id(), dealId)).contains("dispute_settled").doesNotContain("deal_cancelled");
        assertThat(audit("deal", dealId)).extracting(AuditLog::getAction, AuditLog::getToState)
                .contains(tuple("dispute_settled_cancel", "CANCELLED"));
        assertThat(audit("campaign", campaign)).extracting(AuditLog::getAction, AuditLog::getActorId).contains(tuple("completed", null));

        // Overdue is never shown for a closed payment, however late its date.
        deal(brand, dealId).andExpect(jsonPath("$.payments[0].state").value("pending"));
        reminders.remind(at(60, "09:00"));
        assertThat(noticeKinds(brand.id(), dealId)).doesNotContain("payment_overdue", "payment_due_soon");
    }

    @Test
    @DisplayName("FR-03, FR-24: only an admin settles, with an outcome and a note, and only a disputed deal")
    void onlyAnAdminWithANote() throws Exception {
        Account brand = approved("BRAND", "Zain Cafe");
        Account creator = approved("CREATOR", "Ali Eats");
        Account admin = admin("Huda Admin");
        String dealId = activeDeal(brand, creator);
        refused(settle(admin, dealId, "complete", NOTE), 409, "invalid_state");
        raiseDispute(creator, dealId, REASON).andExpect(status().isOk());

        settle(brand, dealId, "complete", NOTE).andExpect(status().isForbidden());
        settle(creator, dealId, "complete", NOTE).andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/admin/deals/" + dealId + "/settle")).andExpect(status().isUnauthorized());
        refused(settle(admin, dealId, "complete", null), 400, "note_required");
        refused(settle(admin, dealId, "complete", "   "), 400, "note_required");
        refused(settle(admin, dealId, "complete", "x".repeat(1001)), 400, "note_too_long");
        refused(settle(admin, dealId, null, NOTE), 400, "validation_failed");
        refused(settle(admin, dealId, "withdrawn", NOTE), 400, "validation_failed");
        refused(settle(admin, dealId, "refund", NOTE), 400, "validation_failed");
        refused(settle(admin, java.util.UUID.randomUUID().toString(), "complete", NOTE), 404, "deal_not_found");
        refused(settle(admin, "not-an-id", "complete", NOTE), 404, "deal_not_found");
        assertThat(dealState(dealId)).isEqualTo("DISPUTED");
        assertThat(one("select count(*) from payments where deal_id = ?::uuid and closed_by_admin_at is not null", Integer.class, dealId))
                .isZero();

        settle(admin, dealId, "return_to_active", "x").andExpect(status().isOk()).andExpect(jsonPath("$.deal.state").value("active"));
    }

    /** What the account's dashboard says is still owed. */
    private long owed(Account account) throws Exception {
        boolean brand = "BRAND".equals(one("select role from users where id = ?::uuid", String.class, account.id()));
        Number owed = com.jayway.jsonpath.JsonPath.read(
                mvc.perform(get("/api/v1/me/dashboard/" + (brand ? "brand" : "creator")).header(HttpHeaders.AUTHORIZATION, account.auth()))
                        .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(),
                brand ? "$.stats.owed" : "$.stats.owedToYou");
        return owed.longValue();
    }

    private static Clock at(int daysAhead, String time) {
        return Clock.fixed(TODAY.plusDays(daysAhead).atTime(LocalTime.parse(time)).atZone(CampaignRules.BAGHDAD).toInstant(), ZoneOffset.UTC);
    }
}
