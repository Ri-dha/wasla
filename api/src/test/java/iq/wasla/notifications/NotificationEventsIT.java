package iq.wasla.notifications;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.Map;

import com.jayway.jsonpath.JsonPath;

import iq.wasla.Signups;
import iq.wasla.deals.PaymentAutoConfirmJob;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;

/** PRD N1, FR-30, FR-13, FR-14: each event writes its notice for the right reader, with its facts and link, and none for whoever did it (THE-22 N-02). */
class NotificationEventsIT extends NotificationsIntegrationTest {

    @Autowired
    PaymentAutoConfirmJob autoConfirm;

    Account brand;
    Account creator;
    String campaign;

    @BeforeEach
    void accounts() throws Exception {
        brand = approved("BRAND", "Zain Cafe");
        creator = approved("CREATOR", "Ali Eats");
        campaign = campaign(brand, new Spec());
    }

    @Test
    @DisplayName("FR-30: an application tells the brand, with the creator, the campaign and a link to the applicants; applying again after withdrawing tells it again")
    void applicationReceived() throws Exception {
        String application = applied(creator, campaign);

        Map<String, Object> notice = notice(brand, "application_received");
        assertThat(notice).containsEntry("topic", "applications").containsEntry("actorName", "Ali Eats")
                .containsEntry("campaignTitle", "Eid sweets box").containsEntry("campaignId", campaign)
                .containsEntry("applicationId", application).containsEntry("userId", brand.id())
                .containsEntry("readAt", null).containsEntry("target", target("applicants", campaign, null));
        assertThat(kinds(creator)).isEmpty();

        withdraw(creator, application).andExpect(status().isOk());
        assertThat(notices(brand, "application_received")).hasSize(1);
        applied(creator, campaign);
        assertThat(notices(brand, "application_received")).hasSize(2);
        assertThat(kinds(creator)).isEmpty();
    }

    @Test
    @DisplayName("FR-13: shortlisting tells the creator; taking it back tells nobody")
    void applicationShortlisted() throws Exception {
        String application = applied(creator, campaign);
        decide(brand, application, "shortlist").andExpect(status().isOk());

        assertThat(notice(creator, "application_shortlisted")).containsEntry("topic", "applications")
                .containsEntry("actorName", "Zain Cafe").containsEntry("campaignTitle", "Eid sweets box")
                .containsEntry("applicationId", application).containsEntry("target", target("applications", null, null));
        assertThat(kinds(brand)).containsExactly("application_received");

        decide(brand, application, "unshortlist").andExpect(status().isOk());
        assertThat(kinds(creator)).containsExactly("application_shortlisted");
    }

    @Test
    @DisplayName("FR-13: accepting an application tells the creator and links to the new deal's terms")
    void applicationAccepted() throws Exception {
        String application = applied(creator, campaign);
        String dealId = JsonPath.read(decide(brand, application, "accept").andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(), "$.dealId");

        assertThat(notice(creator, "application_accepted")).containsEntry("topic", "applications")
                .containsEntry("actorName", "Zain Cafe").containsEntry("campaignTitle", "Eid sweets box")
                .containsEntry("dealId", dealId).containsEntry("applicationId", application)
                .containsEntry("target", target("deal", dealId, "terms"));
        assertThat(kinds(creator)).containsExactly("application_accepted");
        assertThat(kinds(brand)).containsExactly("application_received");
    }

    @Test
    @DisplayName("FR-13: rejecting an application tells the creator")
    void applicationRejected() throws Exception {
        String application = applied(creator, campaign);
        decide(brand, application, "reject").andExpect(status().isOk());

        assertThat(notice(creator, "application_rejected")).containsEntry("actorName", "Zain Cafe")
                .containsEntry("campaignId", campaign).containsEntry("target", target("applications", null, null));
        assertThat(kinds(brand)).containsExactly("application_received");
    }

    @Test
    @DisplayName("FR-14: an invitation tells the creator")
    void invitationReceived() throws Exception {
        String invitation = invited(brand, campaign, creator);

        assertThat(notice(creator, "invitation_received")).containsEntry("topic", "applications")
                .containsEntry("actorName", "Zain Cafe").containsEntry("campaignTitle", "Eid sweets box")
                .containsEntry("applicationId", invitation).containsEntry("target", target("applications", null, null));
        assertThat(kinds(brand)).isEmpty();
    }

    @Test
    @DisplayName("FR-14: accepting an invitation tells the brand and links to the new deal's terms")
    void invitationAccepted() throws Exception {
        String invitation = invited(brand, campaign, creator);
        String dealId = JsonPath.read(answer(creator, invitation, "accept-invitation", "{\"proposedPrice\":300000}")
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(), "$.dealId");

        assertThat(notice(brand, "invitation_accepted")).containsEntry("actorName", "Ali Eats")
                .containsEntry("campaignTitle", "Eid sweets box").containsEntry("dealId", dealId)
                .containsEntry("target", target("deal", dealId, "terms"));
        assertThat(kinds(brand)).containsExactly("invitation_accepted");
        assertThat(kinds(creator)).containsExactly("invitation_received");
    }

    @Test
    @DisplayName("FR-14: declining an invitation tells the brand and links to the campaign")
    void invitationDeclined() throws Exception {
        String invitation = invited(brand, campaign, creator);
        answer(creator, invitation, "decline-invitation", null).andExpect(status().isOk());

        assertThat(notice(brand, "invitation_declined")).containsEntry("actorName", "Ali Eats")
                .containsEntry("applicationId", invitation).containsEntry("target", target("applicants", campaign, null));
        assertThat(kinds(creator)).containsExactly("invitation_received");
    }

    @Test
    @DisplayName("FR-30: new terms tell the other side, with the version")
    void termsChanged() throws Exception {
        String dealId = dealBetween(brand, creator, campaign, 250_000);
        edit(creator, dealId, terms(300_000)).andExpect(status().isCreated());

        assertThat(notice(brand, "terms_changed")).containsEntry("topic", "terms").containsEntry("actorName", "Ali Eats")
                .containsEntry("detail", "2").containsEntry("dealId", dealId).containsEntry("target", target("deal", dealId, "terms"));
        assertThat(notices(creator, "terms_changed")).isEmpty();
    }

    @Test
    @DisplayName("FR-30: the first acceptance tells the other side")
    void termsAccepted() throws Exception {
        String dealId = dealBetween(brand, creator, campaign, 250_000);
        accept(brand, dealId, 1).andExpect(status().isOk());

        assertThat(notice(creator, "terms_accepted")).containsEntry("topic", "terms").containsEntry("actorName", "Zain Cafe")
                .containsEntry("detail", "1").containsEntry("target", target("deal", dealId, "terms"));
        assertThat(notices(brand, "terms_accepted")).isEmpty();
    }

    @Test
    @DisplayName("FR-30: the acceptance that locks the terms tells the other side they are locked, not accepted, and links to the work")
    void termsLocked() throws Exception {
        String dealId = dealBetween(brand, creator, campaign, 250_000);
        lock(brand, creator, dealId);

        assertThat(notice(brand, "terms_locked")).containsEntry("topic", "terms").containsEntry("actorName", "Ali Eats")
                .containsEntry("detail", "1").containsEntry("target", target("deal", dealId, "work"));
        assertThat(notices(brand, "terms_accepted")).isEmpty();
        assertThat(notices(creator, "terms_locked")).isEmpty();
        assertThat(notices(creator, "terms_accepted")).hasSize(1);
    }

    @Test
    @DisplayName("FR-30: a submitted deliverable tells the brand, with its title")
    void deliverableSubmitted() throws Exception {
        String dealId = activeDeal(brand, creator);
        String reel = deliverable(dealId, 1);
        submit(creator, reel).andExpect(status().isOk());

        assertThat(notice(brand, "deliverable_submitted")).containsEntry("topic", "deliverables")
                .containsEntry("actorName", "Ali Eats").containsEntry("deliverableId", reel)
                .containsEntry("detail", one("select title from deliverables where id = ?::uuid", String.class, reel))
                .containsEntry("target", target("deal", dealId, "work"));
        assertThat(notices(creator, "deliverable_submitted")).isEmpty();
    }

    @Test
    @DisplayName("FR-30: an approval tells the creator")
    void deliverableApproved() throws Exception {
        String dealId = activeDeal(brand, creator);
        deliver(brand, creator, dealId);

        assertThat(notice(creator, "deliverable_approved")).containsEntry("topic", "deliverables")
                .containsEntry("actorName", "Zain Cafe").containsEntry("deliverableId", deliverable(dealId, 1))
                .containsEntry("target", target("deal", dealId, "work"));
        assertThat(notices(brand, "deliverable_approved")).isEmpty();
    }

    @Test
    @DisplayName("FR-30: a request for changes tells the creator")
    void changesRequested() throws Exception {
        String dealId = activeDeal(brand, creator);
        String reel = deliverable(dealId, 1);
        submit(creator, reel).andExpect(status().isOk());
        requestChanges(brand, reel, "Brighter please").andExpect(status().isOk());

        assertThat(notice(creator, "changes_requested")).containsEntry("topic", "deliverables")
                .containsEntry("actorName", "Zain Cafe").containsEntry("deliverableId", reel)
                .containsEntry("target", target("deal", dealId, "work"));
        assertThat(notices(brand, "changes_requested")).isEmpty();
    }

    @Test
    @DisplayName("FR-30, FR-26: a payment marked paid tells the creator, with the amount and the day it confirms itself")
    void paymentMarkedPaid() throws Exception {
        String dealId = activeDeal(brand, creator);
        String first = payment(dealId, 1);
        markPaid(brand, first, "TX-991", null).andExpect(status().isOk());

        Map<String, Object> notice = notice(creator, "payment_marked_paid");
        assertThat(notice).containsEntry("topic", "payments").containsEntry("actorName", "Zain Cafe")
                .containsEntry("amount", 125_000).containsEntry("paymentId", first)
                .containsEntry("detail", TODAY.plusDays(14).toString()).containsEntry("target", target("deal", dealId, "work"));
        assertThat(notice.toString()).doesNotContain("TX-991");
        assertThat(notices(brand, "payment_marked_paid")).isEmpty();
    }

    @Test
    @DisplayName("FR-30: a payment taken back tells the creator")
    void paymentTakenBack() throws Exception {
        String dealId = activeDeal(brand, creator);
        String first = payment(dealId, 1);
        markPaid(brand, first).andExpect(status().isOk());
        unmark(brand, first).andExpect(status().isOk());

        assertThat(notice(creator, "payment_unmarked")).containsEntry("topic", "payments").containsEntry("actorName", "Zain Cafe")
                .containsEntry("amount", 125_000).containsEntry("paymentId", first).containsEntry("target", target("deal", dealId, "work"));
        assertThat(notices(brand, "payment_unmarked")).isEmpty();
    }

    @Test
    @DisplayName("FR-30: a payment reported as not received tells the brand")
    void paymentNotReceived() throws Exception {
        String dealId = activeDeal(brand, creator);
        String first = payment(dealId, 1);
        markPaid(brand, first).andExpect(status().isOk());
        notReceived(creator, first, "Nothing arrived").andExpect(status().isOk());

        assertThat(notice(brand, "payment_not_received")).containsEntry("topic", "payments").containsEntry("actorName", "Ali Eats")
                .containsEntry("amount", 125_000).containsEntry("paymentId", first).containsEntry("target", target("deal", dealId, "work"));
        assertThat(notices(creator, "payment_not_received")).isEmpty();
    }

    @Test
    @DisplayName("FR-30: a confirmed payment tells the brand")
    void paymentConfirmed() throws Exception {
        String dealId = activeDeal(brand, creator);
        String first = payment(dealId, 1);
        pay(brand, creator, first);

        assertThat(notice(brand, "payment_confirmed")).containsEntry("topic", "payments").containsEntry("actorName", "Ali Eats")
                .containsEntry("amount", 125_000).containsEntry("paymentId", first).containsEntry("target", target("deal", dealId, "work"));
        assertThat(notices(creator, "payment_confirmed")).isEmpty();
    }

    @Test
    @DisplayName("FR-30, FR-26: a payment the system confirmed tells the brand, with nobody named")
    void paymentAutoConfirmed() throws Exception {
        String dealId = activeDeal(brand, creator);
        String first = payment(dealId, 1);
        markPaid(brand, first).andExpect(status().isOk());
        autoConfirm.confirmOverdue(baghdad(TODAY.plusDays(14), "00:20"));

        assertThat(notice(brand, "payment_auto_confirmed")).containsEntry("topic", "payments").containsEntry("actorName", null)
                .containsEntry("amount", 125_000).containsEntry("paymentId", first).containsEntry("target", target("deal", dealId, "work"));
        assertThat(notices(brand, "payment_confirmed")).isEmpty();
        assertThat(notices(creator, "payment_auto_confirmed")).isEmpty();
    }

    @Test
    @DisplayName("FR-30: cancelling a deal tells the other side")
    void dealCancelled() throws Exception {
        String dealId = dealBetween(brand, creator, campaign, 250_000);
        cancel(creator, dealId).andExpect(status().isOk());

        assertThat(notice(brand, "deal_cancelled")).containsEntry("topic", "terms").containsEntry("actorName", "Ali Eats")
                .containsEntry("dealId", dealId).containsEntry("target", target("deal", dealId, "terms"));
        assertThat(notices(creator, "deal_cancelled")).isEmpty();
    }

    @Test
    @DisplayName("FR-30, FR-22: a completed deal tells both sides, the one whose move completed it too")
    void dealCompleted() throws Exception {
        String dealId = activeDeal(brand, creator);
        finish(brand, creator, dealId);

        for (Account side : List.of(brand, creator)) {
            assertThat(notice(side, "deal_completed")).containsEntry("topic", "terms").containsEntry("actorName", null)
                    .containsEntry("campaignTitle", "Eid sweets box").containsEntry("target", target("deal", dealId, "work"));
        }
    }

    @Test
    @DisplayName("FR-30, FR-23: messages tell the other side in one notice per thread, updated while unread; a new one follows once the thread was opened")
    void messageReceived() throws Exception {
        String dealId = dealBetween(brand, creator, campaign, 250_000);
        sent(creator, dealId, "Can we do 300?");

        Map<String, Object> first = notice(brand, "message_received");
        assertThat(first).containsEntry("topic", "messages").containsEntry("actorName", "Ali Eats").containsEntry("count", 1)
                .containsEntry("detail", "Can we do 300?").containsEntry("campaignTitle", "Eid sweets box")
                .containsEntry("target", target("deal", dealId, "messages"));
        assertThat(notices(creator, "message_received")).isEmpty();

        sent(creator, dealId, "x".repeat(200));
        Map<String, Object> updated = notice(brand, "message_received");
        assertThat(updated).containsEntry("id", first.get("id")).containsEntry("count", 2).containsEntry("detail", "x".repeat(140));
        assertThat((String) updated.get("createdAt")).isGreaterThan((String) first.get("createdAt"));

        messages(brand, dealId).andExpect(status().isOk());
        assertThat(notice(brand, "message_received").get("readAt")).isNotNull();
        sent(creator, dealId, "Still there?");
        assertThat(notices(brand, "message_received")).hasSize(2).first().satisfies(fresh -> assertThat(fresh)
                .containsEntry("count", 1).containsEntry("detail", "Still there?").containsEntry("readAt", null));

        sent(brand, dealId, "Yes");
        assertThat(notice(creator, "message_received")).containsEntry("actorName", "Zain Cafe").containsEntry("count", 1);
    }

    @Test
    @DisplayName("FR-30, FR-02: an approved document tells the user; a rejected one tells them with the reviewer's note")
    void accountDecided() throws Exception {
        Account approvedOne = signUp("CREATOR", "Sara Travels");
        Account rejectedOne = signUp("BRAND", "Dijla Books");
        String admin = adminAuth();

        mvc.perform(post("/api/v1/admin/users/" + approvedOne.id() + "/document/approve").header(HttpHeaders.AUTHORIZATION, admin))
                .andExpect(status().isOk());
        mvc.perform(post("/api/v1/admin/users/" + rejectedOne.id() + "/document/reject").header(HttpHeaders.AUTHORIZATION, admin)
                .contentType(MediaType.APPLICATION_JSON).content("{\"note\":\"The licence has expired\"}")).andExpect(status().isOk());

        assertThat(notice(approvedOne, "account_approved")).containsEntry("topic", "account")
                .containsEntry("target", target("profile", null, null));
        assertThat(notice(rejectedOne, "account_rejected")).containsEntry("topic", "account")
                .containsEntry("detail", "The licence has expired").containsEntry("target", target("profile", null, null));
    }

    @Test
    @DisplayName("FR-30, FR-04: a sign-up tells every admin there is an account to review, and so does a replaced document")
    void accountToReview() throws Exception {
        Account firstAdmin = admin();
        Account secondAdmin = admin();
        Account newcomer = signUp("BRAND", "Dijla Books");

        for (Account admin : List.of(firstAdmin, secondAdmin)) {
            assertThat(notice(admin, "account_to_review")).containsEntry("topic", "account")
                    .containsEntry("actorName", "Dijla Books").containsEntry("target", target("admin_users", null, null));
        }
        assertThat(kinds(newcomer)).isEmpty();

        mvc.perform(post("/api/v1/admin/users/" + newcomer.id() + "/document/reject").header(HttpHeaders.AUTHORIZATION, firstAdmin.auth())
                .contentType(MediaType.APPLICATION_JSON).content("{\"note\":\"Unreadable\"}")).andExpect(status().isOk());
        mvc.perform(multipart(HttpMethod.PUT, "/api/v1/me/document").file(Signups.document())
                .header(HttpHeaders.AUTHORIZATION, newcomer.auth())).andExpect(status().isOk());

        assertThat(notices(firstAdmin, "account_to_review")).hasSize(2);
        assertThat(notices(secondAdmin, "account_to_review")).hasSize(2);
        assertThat(kinds(newcomer)).containsExactly("account_rejected");
    }

    private Account admin() {
        String auth = adminAuth();
        String token = auth.substring("Bearer ".length());
        String payload = new String(java.util.Base64.getUrlDecoder().decode(token.split("\\.")[1]), java.nio.charset.StandardCharsets.UTF_8);
        return new Account(JsonPath.read(payload, "$.sub"), auth);
    }
}
