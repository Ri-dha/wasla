package iq.wasla.deals;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;

import iq.wasla.common.audit.AuditLog;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** PRD D4, FR-21, FR-03: the brand approves a submitted deliverable or asks for changes within the agreed revisions (THE-19 DL-03). */
class DeliverableReviewIT extends DealsIntegrationTest {

    @Test
    @DisplayName("FR-21: the brand approves; the deliverable is approved for good, the deal back to active, both audited, and the list counts it")
    void approve() throws Exception {
        Account brand = approved("BRAND", "Zain Cafe");
        Account creator = approved("CREATOR", "Ali Eats");
        String dealId = activeDeal(brand, creator);
        String id = deliverable(dealId, 1);
        submit(creator, id).andExpect(status().isOk());

        approve(brand, id).andExpect(status().isOk())
                .andExpect(jsonPath("$.state").value("approved"))
                .andExpect(jsonPath("$.approvedAt").isNotEmpty())
                .andExpect(jsonPath("$.can.approve").value(false))
                .andExpect(jsonPath("$.can.requestChanges").value(false));

        assertThat(dealState(dealId)).isEqualTo("ACTIVE");
        deal(brand, dealId).andExpect(jsonPath("$.deliverablesApproved").value(1))
                .andExpect(jsonPath("$.deal.revisionsUsed").value(0))
                .andExpect(jsonPath("$.revisionsLeft").value(1))
                .andExpect(jsonPath("$.nextStep").value("mark_payment"));
        deal(creator, dealId).andExpect(jsonPath("$.nextStep").value("waiting_for_payment"));
        myDeals(brand).andExpect(jsonPath("$.rows[0].deliverablesApproved").value(1))
                .andExpect(jsonPath("$.counts.active").value(1)).andExpect(jsonPath("$.counts.inReview").value(0));

        refused(approve(brand, id), 409, "invalid_state");
        refused(requestChanges(brand, id, "More"), 409, "invalid_state");
        List<AuditLog> rows = audit("deliverable", id);
        assertThat(rows).extracting(AuditLog::getAction, AuditLog::getFromState, AuditLog::getToState)
                .containsExactly(tuple("submitted", "TODO", "SUBMITTED"), tuple("approved", "SUBMITTED", "APPROVED"));
        assertThat(rows.get(1).getActorId()).hasToString(brand.id());
        assertThat(audit("deal", dealId)).extracting(AuditLog::getAction, AuditLog::getFromState, AuditLog::getToState)
                .contains(tuple("review_started", "ACTIVE", "IN_REVIEW"), tuple("review_finished", "IN_REVIEW", "ACTIVE"));
    }

    @Test
    @DisplayName("FR-21: asking for changes needs a note of up to 1,000 characters, else 400 validation_failed on note and nothing changes")
    void requestChangesNeedsANote() throws Exception {
        Account brand = approved("BRAND", "Zain Cafe");
        Account creator = approved("CREATOR", "Ali Eats");
        String dealId = activeDeal(brand, creator);
        String id = deliverable(dealId, 1);
        submit(creator, id).andExpect(status().isOk());

        for (String note : new String[] {null, "", "   ", "x".repeat(1001)}) {
            refused(requestChanges(brand, id, note), 400, "validation_failed");
        }
        requestChanges(brand, id, "").andExpect(jsonPath("$.fields.note").isNotEmpty());
        assertThat(deliverableState(id)).isEqualTo("SUBMITTED");
        deal(brand, dealId).andExpect(jsonPath("$.deal.revisionsUsed").value(0));

        requestChanges(brand, id, "x".repeat(1000)).andExpect(status().isOk());
    }

    @Test
    @DisplayName("FR-21: each change request uses one agreed revision; with none left the request answers 409 revisions_exhausted and nothing changes, and the brand can still approve")
    void revisions() throws Exception {
        Account brand = approved("BRAND", "Zain Cafe");
        Account creator = approved("CREATOR", "Ali Eats");
        String dealId = dealBetween(brand, creator);
        edit(brand, dealId, terms(250_000, TODAY.plusDays(20).toString(), 2, "paid_ads_3m")).andExpect(status().isCreated());
        accept(creator, dealId, 2).andExpect(status().isOk()).andExpect(jsonPath("$.deal.state").value("active"));
        String id = deliverable(dealId, 1);

        for (int used = 1; used <= 2; used++) {
            submit(creator, id).andExpect(status().isOk());
            requestChanges(brand, id, "Round " + used).andExpect(status().isOk())
                    .andExpect(jsonPath("$.state").value("changes_requested"))
                    .andExpect(jsonPath("$.changeNote").value("Round " + used));
            assertThat(dealState(dealId)).isEqualTo("ACTIVE");
            deal(brand, dealId).andExpect(jsonPath("$.deal.revisionsUsed").value(used))
                    .andExpect(jsonPath("$.revisionsLeft").value(2 - used))
                    .andExpect(jsonPath("$.nextStep").value("waiting_for_creator"));
        }

        submit(creator, id).andExpect(status().isOk());
        deal(brand, dealId).andExpect(jsonPath("$.deliverables[0].can.approve").value(true))
                .andExpect(jsonPath("$.deliverables[0].can.requestChanges").value(false));
        refused(requestChanges(brand, id, "Round 3"), 409, "revisions_exhausted");
        assertThat(deliverableState(id)).isEqualTo("SUBMITTED");
        assertThat(dealState(dealId)).isEqualTo("IN_REVIEW");
        deal(creator, dealId).andExpect(jsonPath("$.deal.revisionsUsed").value(2))
                .andExpect(jsonPath("$.deliverables[0].changeNote").value("Round 2"));
        assertThat(audit("deliverable", id)).extracting(AuditLog::getAction)
                .containsExactly("submitted", "changes_requested", "submitted", "changes_requested", "submitted");

        approve(brand, id).andExpect(status().isOk()).andExpect(jsonPath("$.state").value("approved"));
    }

    @Test
    @DisplayName("FR-20, FR-21: the deal is in review while any deliverable waits for the brand and active once none does")
    void dealFollowsEveryDeliverable() throws Exception {
        Account brand = approved("BRAND", "Zain Cafe");
        Account creator = approved("CREATOR", "Ali Eats");
        Spec spec = new Spec();
        spec.platforms = List.of("INSTAGRAM", "TIKTOK");
        spec.types = List.of("REEL", "VIDEO");
        String dealId = dealBetween(brand, creator, campaign(brand, spec), 250_000);
        lock(brand, creator, dealId);
        String reel = deliverable(dealId, 1);
        String video = deliverable(dealId, 2);

        submit(creator, reel).andExpect(status().isOk());
        refused(submit(creator, video), 400, "validation_failed");
        submit(creator, video, "https://www.tiktok.com/@ali/video/7", null).andExpect(status().isOk());
        approve(brand, reel).andExpect(status().isOk());
        assertThat(dealState(dealId)).isEqualTo("IN_REVIEW");
        deal(creator, dealId).andExpect(jsonPath("$.deliverablesApproved").value(1))
                .andExpect(jsonPath("$.nextStep").value("waiting_for_other_side"));

        requestChanges(brand, video, "Shorter").andExpect(status().isOk());
        assertThat(dealState(dealId)).isEqualTo("ACTIVE");
        deal(creator, dealId).andExpect(jsonPath("$.nextStep").value("submit_deliverable"));
    }

    @Test
    @DisplayName("FR-21, FR-03: only the deal's brand reviews, and only what is submitted: another brand gets 404, the deal's creator and an admin 403, a deliverable not submitted 409")
    void onlyTheDealsBrand() throws Exception {
        Account brand = approved("BRAND", "Zain Cafe");
        Account creator = approved("CREATOR", "Ali Eats");
        Account otherBrand = approved("BRAND", "Other Cafe");
        Account admin = new Account("", adminAuth());
        String id = deliverable(activeDeal(brand, creator), 1);

        refused(approve(brand, id), 409, "invalid_state");
        refused(requestChanges(brand, id, "More"), 409, "invalid_state");
        submit(creator, id).andExpect(status().isOk());

        refused(approve(otherBrand, id), 404, "deliverable_not_found");
        refused(requestChanges(otherBrand, id, "More"), 404, "deliverable_not_found");
        refused(approve(brand, "nope"), 404, "deliverable_not_found");
        for (Account refusedAccount : new Account[] {creator, admin}) {
            approve(refusedAccount, id).andExpect(status().isForbidden());
            requestChanges(refusedAccount, id, "More").andExpect(status().isForbidden());
        }
        assertThat(deliverableState(id)).isEqualTo("SUBMITTED");
    }
}
