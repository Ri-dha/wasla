package iq.wasla.deals;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;

import iq.wasla.campaigns.TestClock;
import iq.wasla.common.audit.AuditLog;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** PRD D3, FR-20, FR-03: the creator submits a deliverable and the deal goes in review (THE-19 DL-02). */
class DeliverableSubmitIT extends DealsIntegrationTest {

    @Test
    @DisplayName("FR-20: the creator submits a post link; the deliverable is submitted, the deal in review, both audited, and each side sees its next step")
    void submittingPutsTheDealInReview() throws Exception {
        Account brand = approved("BRAND", "Zain Cafe");
        Account creator = approved("CREATOR", "Ali Eats");
        String dealId = activeDeal(brand, creator);
        String id = deliverable(dealId, 1);

        deal(creator, dealId).andExpect(jsonPath("$.deliverables[0].can.submit").value(true))
                .andExpect(jsonPath("$.deliverables[0].can.approve").value(false));
        deal(brand, dealId).andExpect(jsonPath("$.deliverables[0].can.submit").value(false))
                .andExpect(jsonPath("$.deliverables[0].can.approve").value(false));

        submit(creator, id).andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(id))
                .andExpect(jsonPath("$.dealId").value(dealId))
                .andExpect(jsonPath("$.state").value("submitted"))
                .andExpect(jsonPath("$.postUrl").value(REEL_LINK))
                .andExpect(jsonPath("$.screenshot").value(nullValue()))
                .andExpect(jsonPath("$.submittedAt").isNotEmpty())
                .andExpect(jsonPath("$.daysLate").value(0))
                .andExpect(jsonPath("$.can.submit").value(true));

        assertThat(dealState(dealId)).isEqualTo("IN_REVIEW");
        deal(brand, dealId).andExpect(jsonPath("$.deal.state").value("in_review"))
                .andExpect(jsonPath("$.nextStep").value("review_deliverable"))
                .andExpect(jsonPath("$.deliverables[0].state").value("submitted"))
                .andExpect(jsonPath("$.deliverables[0].can.approve").value(true))
                .andExpect(jsonPath("$.deliverables[0].can.requestChanges").value(true))
                .andExpect(jsonPath("$.deliverables[0].can.submit").value(false));
        deal(creator, dealId).andExpect(jsonPath("$.nextStep").value("waiting_for_other_side"));
        deal(new Account("", adminAuth()), dealId).andExpect(jsonPath("$.deliverables[0].can.submit").value(false))
                .andExpect(jsonPath("$.deliverables[0].can.approve").value(false))
                .andExpect(jsonPath("$.deliverables[0].can.requestChanges").value(false));
        myDeals(brand, "in_review").andExpect(jsonPath("$.rows.length()").value(1))
                .andExpect(jsonPath("$.counts.inReview").value(1)).andExpect(jsonPath("$.counts.active").value(0));

        List<AuditLog> rows = audit("deliverable", id);
        assertThat(rows).extracting(AuditLog::getAction, AuditLog::getFromState, AuditLog::getToState)
                .containsExactly(org.assertj.core.api.Assertions.tuple("submitted", "TODO", "SUBMITTED"));
        assertThat(rows.get(0).getActorId()).hasToString(creator.id());
        assertThat(audit("deal", dealId)).extracting(AuditLog::getAction, AuditLog::getFromState, AuditLog::getToState)
                .contains(org.assertj.core.api.Assertions.tuple("review_started", "ACTIVE", "IN_REVIEW"));
    }

    @Test
    @DisplayName("FR-20: a post link is https and on the deliverable's platform, else 400 validation_failed on postUrl and nothing changes")
    void linkRules() throws Exception {
        Account brand = approved("BRAND", "Zain Cafe");
        Account creator = approved("CREATOR", "Ali Eats");
        String dealId = activeDeal(brand, creator);
        String id = deliverable(dealId, 1);

        for (String link : new String[] {null, "", "http://www.instagram.com/reel/C8abc/", "https://www.tiktok.com/@ali/video/1",
                "https://youtu.be/abc", "https://instagram.com.evil.example/reel/1", "instagram.com/reel/1"}) {
            refused(submit(creator, id, link, null), 400, "validation_failed");
        }
        submit(creator, id, "https://example.com/x", null).andExpect(jsonPath("$.fields.postUrl").isNotEmpty());
        assertThat(deliverableState(id)).isEqualTo("TODO");
        assertThat(dealState(dealId)).isEqualTo("ACTIVE");

        for (String link : new String[] {"https://instagram.com/p/abc", "https://m.instagram.com/reel/abc?x=1"}) {
            submit(creator, id, link, null).andExpect(status().isOk()).andExpect(jsonPath("$.postUrl").value(link));
        }
    }

    @Test
    @DisplayName("FR-20, FR-03, NFR-03: a screenshot is the creator's own JPG or PNG uploaded for that; the deal's two parties and an admin read it, nobody else")
    void screenshot() throws Exception {
        Account brand = approved("BRAND", "Zain Cafe");
        Account creator = approved("CREATOR", "Ali Eats");
        Account otherCreator = approved("CREATOR", "Sara Travels");
        Account otherBrand = approved("BRAND", "Other Cafe");
        String dealId = activeDeal(brand, creator);
        String id = deliverable(dealId, 1);

        byte[] pdf = "%PDF-1.7\n%%EOF\n".getBytes(java.nio.charset.StandardCharsets.US_ASCII);
        refused(upload(creator, pdf, "DELIVERABLE_SCREENSHOT"), 415, "file_type_not_allowed");
        refused(submit(creator, id, REEL_LINK, uploaded(otherCreator, "DELIVERABLE_SCREENSHOT")), 400, "file_not_allowed");
        refused(submit(creator, id, REEL_LINK, uploaded(creator, "MESSAGE_ATTACHMENT")), 400, "file_not_allowed");
        refused(submit(creator, id, REEL_LINK, "not-a-file"), 400, "file_not_allowed");
        assertThat(deliverableState(id)).isEqualTo("TODO");

        String fileId = uploaded(creator, "DELIVERABLE_SCREENSHOT");
        refused(file(brand, fileId), 404, "file_not_found");
        submit(creator, id, REEL_LINK, fileId).andExpect(status().isOk())
                .andExpect(jsonPath("$.screenshot.id").value(fileId))
                .andExpect(jsonPath("$.screenshot.contentType").value("image/png"))
                .andExpect(jsonPath("$.screenshot.url").value("/api/v1/files/" + fileId));

        for (Account reader : new Account[] {brand, creator, new Account("", adminAuth())}) {
            deal(reader, dealId).andExpect(jsonPath("$.deliverables[0].screenshot.id").value(fileId))
                    .andExpect(jsonPath("$.deliverables[0].screenshot.url").value("/api/v1/files/" + fileId));
            file(reader, fileId).andExpect(status().isOk()).andExpect(content().bytes(PNG));
        }
        for (Account stranger : new Account[] {otherBrand, otherCreator}) {
            refused(file(stranger, fileId), 404, "file_not_found");
        }

        submit(creator, id).andExpect(status().isOk()).andExpect(jsonPath("$.screenshot").value(nullValue()));
        refused(file(brand, fileId), 404, "file_not_found");
    }

    @Test
    @DisplayName("FR-20: submitting again while the brand has not decided replaces the submission and uses no revision; after changes were asked it goes back to the brand")
    void submittingAgain() throws Exception {
        Account brand = approved("BRAND", "Zain Cafe");
        Account creator = approved("CREATOR", "Ali Eats");
        String dealId = activeDeal(brand, creator);
        String id = deliverable(dealId, 1);

        submit(creator, id).andExpect(status().isOk());
        submit(creator, id, "https://www.instagram.com/reel/second/", null).andExpect(status().isOk())
                .andExpect(jsonPath("$.state").value("submitted"))
                .andExpect(jsonPath("$.postUrl").value("https://www.instagram.com/reel/second/"));
        deal(brand, dealId).andExpect(jsonPath("$.deal.state").value("in_review"))
                .andExpect(jsonPath("$.deal.revisionsUsed").value(0)).andExpect(jsonPath("$.revisionsLeft").value(1));

        requestChanges(brand, id, "Brighter light").andExpect(status().isOk());
        deal(creator, dealId).andExpect(jsonPath("$.deal.state").value("active"))
                .andExpect(jsonPath("$.nextStep").value("submit_deliverable"))
                .andExpect(jsonPath("$.deliverables[0].state").value("changes_requested"))
                .andExpect(jsonPath("$.deliverables[0].changeNote").value("Brighter light"))
                .andExpect(jsonPath("$.deliverables[0].can.submit").value(true));

        submit(creator, id, "https://www.instagram.com/reel/third/", null).andExpect(status().isOk())
                .andExpect(jsonPath("$.state").value("submitted"))
                .andExpect(jsonPath("$.changeNote").value("Brighter light"));
        assertThat(dealState(dealId)).isEqualTo("IN_REVIEW");
        assertThat(audit("deliverable", id)).extracting(AuditLog::getFromState, AuditLog::getToState)
                .containsExactly(org.assertj.core.api.Assertions.tuple("TODO", "SUBMITTED"),
                        org.assertj.core.api.Assertions.tuple("SUBMITTED", "SUBMITTED"),
                        org.assertj.core.api.Assertions.tuple("SUBMITTED", "CHANGES_REQUESTED"),
                        org.assertj.core.api.Assertions.tuple("CHANGES_REQUESTED", "SUBMITTED"));
    }

    @Test
    @DisplayName("FR-20, FR-03: only the deal's creator submits: another creator gets 404, the deal's brand and an admin 403, a signed-out request 401")
    void onlyTheDealsCreator() throws Exception {
        Account brand = approved("BRAND", "Zain Cafe");
        Account creator = approved("CREATOR", "Ali Eats");
        String id = deliverable(activeDeal(brand, creator), 1);

        refused(submit(approved("CREATOR", "Sara Travels"), id), 404, "deliverable_not_found");
        refused(submit(creator, java.util.UUID.randomUUID().toString()), 404, "deliverable_not_found");
        refused(submit(creator, "nope"), 404, "deliverable_not_found");
        submit(brand, id).andExpect(status().isForbidden());
        submit(new Account("", adminAuth()), id).andExpect(status().isForbidden());
        submit(new Account("", "Bearer nope"), id).andExpect(status().isUnauthorized());
        assertThat(deliverableState(id)).isEqualTo("TODO");
    }

    @Test
    @DisplayName("FR-20: nothing is submitted on a deal that is negotiating or cancelled, or on an approved deliverable: 409 invalid_state")
    void onlyWhileTheDealRuns() throws Exception {
        Account brand = approved("BRAND", "Zain Cafe");
        Account creator = approved("CREATOR", "Ali Eats");
        String dealId = activeDeal(brand, creator);
        String id = deliverable(dealId, 1);

        asSystem("update deals set state = 'DISPUTED' where id = ?::uuid", dealId);
        refused(submit(creator, id), 409, "invalid_state");
        asSystem("update deals set state = 'ACTIVE' where id = ?::uuid", dealId);
        asSystem("update deals set state = 'COMPLETED', completed_at = now() where id = ?::uuid", dealId);
        refused(submit(creator, id), 409, "invalid_state");
        deal(creator, dealId).andExpect(jsonPath("$.deliverables[0].can.submit").value(false));
        asSystem("update deals set state = 'ACTIVE', completed_at = null where id = ?::uuid", dealId);

        submit(creator, id).andExpect(status().isOk());
        approve(brand, id).andExpect(status().isOk());
        refused(submit(creator, id), 409, "invalid_state");
        deal(creator, dealId).andExpect(jsonPath("$.deliverables[0].can.submit").value(false));

        String negotiating = dealBetween(brand, approved("CREATOR", "Sara Travels"));
        deal(brand, negotiating).andExpect(jsonPath("$.deliverables.length()").value(0));
        cancel(brand, negotiating).andExpect(status().isOk());
        deal(brand, negotiating).andExpect(jsonPath("$.deliverables.length()").value(0));
    }

    @Test
    @DisplayName("FR-20: a late submission is accepted; days late are counted in Asia/Baghdad, to today while it is open and to the day it was submitted after")
    void lateIsAcceptedAndCounted() throws Exception {
        Account brand = approved("BRAND", "Zain Cafe");
        Account creator = approved("CREATOR", "Ali Eats");
        String dealId = activeDeal(brand, creator);
        String id = deliverable(dealId, 1);

        TestClock.setBaghdad(TODAY.plusDays(20) + "T23:30:00");
        deal(brand, dealId).andExpect(jsonPath("$.deliverables[0].daysLate").value(0));
        TestClock.setBaghdad(TODAY.plusDays(23) + "T00:30:00");
        deal(brand, dealId).andExpect(jsonPath("$.deliverables[0].daysLate").value(3));

        submit(creator, id).andExpect(status().isOk()).andExpect(jsonPath("$.daysLate").value(3));
        TestClock.setBaghdad(TODAY.plusDays(30) + "T12:00:00");
        deal(creator, dealId).andExpect(jsonPath("$.deliverables[0].daysLate").value(3));
        approve(brand, id).andExpect(status().isOk()).andExpect(jsonPath("$.daysLate").value(3));
    }
}
