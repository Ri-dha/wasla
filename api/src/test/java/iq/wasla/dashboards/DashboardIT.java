package iq.wasla.dashboards;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import com.jayway.jsonpath.JsonPath;

import iq.wasla.AccountIntegrationTest;
import iq.wasla.campaigns.TestClock;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** THE-38 N-06, N-07: the brand's and the creator's dashboard, counted from live rows. */
class DashboardIT extends AccountIntegrationTest {

    private int published;

    /** An open campaign of the brand; each one is published after the one before. */
    private String campaign(Account brand, String title, int deadlineInDays, String... niches) {
        Spec spec = new Spec();
        spec.title = title;
        spec.deadline = TODAY.plusDays(deadlineInDays);
        spec.publishedAt = Instant.now().minusSeconds(3600).plusSeconds(published++);
        if (niches.length > 0) {
            spec.niches = List.of(niches);
        }
        return campaign(brand, spec);
    }

    @Test
    @DisplayName("FR-03: the brand's dashboard counts its own campaigns, applicants, deals and money, lists each thing to act on, and shows nothing of another brand")
    void brandDashboard() throws Exception {
        Account brand = approved("BRAND", "Zain Cafe");
        Account ali = approved("CREATOR", "Ali Eats");
        Account sara = approved("CREATOR", "Sara Travels");
        Account noor = approved("CREATOR", "Noor Style");
        Account omar = approved("CREATOR", "Omar Tech");

        String reviewDeal = dealBetween(brand, ali, campaign(brand, "First", 10), 250_000);
        lock(brand, ali, reviewDeal);
        String submitted = deliverable(reviewDeal, 1);
        submit(ali, submitted).andExpect(status().isOk());
        markPaid(brand, payment(reviewDeal, 1)).andExpect(status().isOk());

        String overdueDeal = dealBetween(brand, sara, campaign(brand, "Second", 10), 250_000);
        lock(brand, sara, overdueDeal);

        String third = campaign(brand, "Third", 10);
        String termsDeal = dealBetween(brand, noor, third, 250_000);
        edit(noor, termsDeal, terms(300_000)).andExpect(status().isCreated());

        String fourth = campaign(brand, "Fourth", 30);
        applied(omar, fourth);
        Spec draft = new Spec();
        draft.state = "DRAFT";
        campaign(brand, draft);

        Account otherBrand = approved("BRAND", "Other Brand");
        String theirs = campaign(otherBrand, "Theirs", 10);
        applied(omar, theirs);
        lock(otherBrand, ali, dealBetween(otherBrand, ali, theirs, 500_000));

        // Nine days on: the first payment of each deal was due after seven.
        TestClock.setBaghdad(TODAY.plusDays(9) + "T12:00:00");
        String body = dashboard(brand, "brand").andExpect(status().isOk())
                .andExpect(jsonPath("$.brand.name").value("Zain Cafe"))
                .andExpect(jsonPath("$.stats.openCampaigns").value(4))
                .andExpect(jsonPath("$.stats.campaignsClosingThisWeek").value(3))
                .andExpect(jsonPath("$.stats.newApplicants").value(1))
                .andExpect(jsonPath("$.stats.activeDeals").value(2))
                .andExpect(jsonPath("$.stats.dealsWaitingForReview").value(1))
                .andExpect(jsonPath("$.stats.owed").value(375_000))
                .andExpect(jsonPath("$.stats.overdue").value(125_000))
                .andExpect(jsonPath("$.attention", hasSize(4)))
                .andExpect(jsonPath("$.attention[0].kind").value("review_deliverable"))
                .andExpect(jsonPath("$.attention[0].actorName").value("Ali Eats"))
                .andExpect(jsonPath("$.attention[0].dealId").value(reviewDeal))
                .andExpect(jsonPath("$.attention[0].deliverableId").value(submitted))
                .andExpect(jsonPath("$.attention[0].deliverableTitle").value("1 reel"))
                .andExpect(jsonPath("$.attention[0].campaignTitle").value("First"))
                .andExpect(jsonPath("$.attention[0].revisionsLeft").value(1))
                .andExpect(jsonPath("$.attention[1].kind").value("payment_overdue"))
                .andExpect(jsonPath("$.attention[1].actorName").value("Sara Travels"))
                .andExpect(jsonPath("$.attention[1].paymentId").value(payment(overdueDeal, 1)))
                .andExpect(jsonPath("$.attention[1].amount").value(125_000))
                .andExpect(jsonPath("$.attention[1].dueDate").value(TODAY.plusDays(7).toString()))
                .andExpect(jsonPath("$.attention[1].days").value(2))
                .andExpect(jsonPath("$.attention[2].kind").value("terms_changed"))
                .andExpect(jsonPath("$.attention[2].actorName").value("Noor Style"))
                .andExpect(jsonPath("$.attention[2].dealId").value(termsDeal))
                .andExpect(jsonPath("$.attention[2].changes[?(@.field == 'price')].to").value("300000"))
                .andExpect(jsonPath("$.attention[3].kind").value("new_applicants"))
                .andExpect(jsonPath("$.attention[3].campaignId").value(fourth))
                .andExpect(jsonPath("$.attention[3].count").value(1))
                .andExpect(jsonPath("$.attention[3].days").value(21))
                .andExpect(jsonPath("$.campaigns", hasSize(3)))
                .andExpect(jsonPath("$.campaigns[0].campaign.id").value(fourth))
                .andExpect(jsonPath("$.campaigns[0].counts.newApplicants").value(1))
                .andExpect(jsonPath("$.campaigns[1].campaign.id").value(third))
                .andExpect(jsonPath("$.campaigns[1].counts.dealsInProgress").value(1))
                .andReturn().getResponse().getContentAsString();
        assertThat(body).doesNotContain("Theirs").doesNotContain("Other Brand");

        // Opening the applicant list marks them seen: the state changed, so the row goes.
        applicants(brand, fourth).andExpect(status().isOk());
        dashboard(brand, "brand").andExpect(jsonPath("$.stats.newApplicants").value(0))
                .andExpect(jsonPath("$.attention", hasSize(3)));
        // Reading every notice hides nothing that is still to do.
        postJson(brand, "/api/v1/me/notifications/read-all", "{}").andExpect(status().isNoContent());
        dashboard(brand, "brand").andExpect(jsonPath("$.attention", hasSize(3)));
    }

    @Test
    @DisplayName("FR-03: the attention list holds at most 10 rows, the most urgent first")
    void attentionIsCapped() throws Exception {
        Account brand = approved("BRAND", "Zain Cafe");
        Account creator = approved("CREATOR", "Ali Eats");
        for (int i = 0; i < 11; i++) {
            applied(creator, campaign(brand, "Campaign " + i, 30 - i));
        }
        Account sara = approved("CREATOR", "Sara Travels");
        lock(brand, sara, dealBetween(brand, sara, campaign(brand, "With a deal", 10), 250_000));

        TestClock.setBaghdad(TODAY.plusDays(8) + "T12:00:00");
        dashboard(brand, "brand").andExpect(status().isOk())
                .andExpect(jsonPath("$.stats.newApplicants").value(11))
                .andExpect(jsonPath("$.attention", hasSize(10)))
                .andExpect(jsonPath("$.attention[0].kind").value("payment_overdue"))
                .andExpect(jsonPath("$.attention[1].kind").value("new_applicants"))
                .andExpect(jsonPath("$.attention[1].campaignTitle").value("Campaign 10"))
                .andExpect(jsonPath("$.attention[9].campaignTitle").value("Campaign 2"));
    }

    @Test
    @DisplayName("FR-03: the creator's dashboard counts their own applications, invitations, deals and money, lists each thing to act on, and suggests open campaigns in their niches")
    void creatorDashboard() throws Exception {
        Account creator = approved("CREATOR", "Ali Eats");
        niches(creator, "food", "beauty");
        Account zain = approved("BRAND", "Zain Cafe");
        Account noor = approved("BRAND", "Noor Skincare");
        Account tech = approved("BRAND", "Tech House");

        String payDeal = dealBetween(zain, creator, campaign(zain, "Paid one", 10), 250_000);
        lock(zain, creator, payDeal);
        markPaid(zain, payment(payDeal, 1)).andExpect(status().isOk());

        String changesDeal = dealBetween(noor, creator, campaign(noor, "Changes one", 10), 250_000);
        lock(noor, creator, changesDeal);
        String redo = deliverable(changesDeal, 1);
        submit(creator, redo).andExpect(status().isOk());
        requestChanges(noor, redo, "Show the label.").andExpect(status().isOk());

        String termsDeal = dealBetween(tech, creator, campaign(tech, "Terms one", 10), 250_000);
        edit(tech, termsDeal, terms(200_000)).andExpect(status().isCreated());

        String invitedTo = campaign(zain, "Invited one", 40);
        String invitation = invited(zain, invitedTo, creator);
        applied(creator, campaign(noor, "Waiting one", 40));
        String shortlisted = applied(creator, campaign(noor, "Shortlisted one", 40));
        decide(noor, shortlisted, "shortlist").andExpect(status().isOk());

        String suggestedFood = campaign(tech, "Suggested food", 40, "food");
        String suggestedBeauty = campaign(noor, "Suggested beauty", 40, "tech", "beauty");
        campaign(tech, "Another niche", 40, "gaming");
        Spec closed = new Spec();
        closed.title = "Closed already";
        closed.state = "CLOSED";
        campaign(tech, closed);
        Account pending = signUp("BRAND", "Not approved");
        campaign(pending, "Hidden brand", 40, "food");

        Account otherCreator = approved("CREATOR", "Sara Travels");
        lock(zain, otherCreator, dealBetween(zain, otherCreator, campaign(zain, "Not mine", 40, "gaming"), 900_000));

        TestClock.setBaghdad(TODAY.plusDays(15) + "T12:00:00");
        String body = dashboard(creator, "creator").andExpect(status().isOk())
                .andExpect(jsonPath("$.profile.profile.displayName").value("Ali Eats"))
                .andExpect(jsonPath("$.staleAccounts", hasSize(0)))
                .andExpect(jsonPath("$.stats.applicationsWaiting").value(2))
                .andExpect(jsonPath("$.stats.shortlisted").value(1))
                .andExpect(jsonPath("$.stats.invitations").value(1))
                .andExpect(jsonPath("$.stats.invitationFrom").value("Zain Cafe"))
                .andExpect(jsonPath("$.stats.activeDeals").value(2))
                .andExpect(jsonPath("$.stats.deliverablesDueThisWeek").value(2))
                .andExpect(jsonPath("$.stats.owedToYou").value(500_000))
                .andExpect(jsonPath("$.stats.markedPaidToConfirm").value(125_000))
                .andExpect(jsonPath("$.attention", hasSize(5)))
                .andExpect(jsonPath("$.attention[0].kind").value("confirm_payment"))
                .andExpect(jsonPath("$.attention[0].actorName").value("Zain Cafe"))
                .andExpect(jsonPath("$.attention[0].paymentId").value(payment(payDeal, 1)))
                .andExpect(jsonPath("$.attention[0].amount").value(125_000))
                .andExpect(jsonPath("$.attention[0].dealId").value(payDeal))
                .andExpect(jsonPath("$.attention[3].kind").value("terms_changed"))
                .andExpect(jsonPath("$.attention[3].actorName").value("Tech House"))
                .andExpect(jsonPath("$.attention[3].dealId").value(termsDeal))
                .andExpect(jsonPath("$.attention[4].kind").value("invitation"))
                .andExpect(jsonPath("$.attention[4].applicationId").value(invitation))
                .andExpect(jsonPath("$.attention[4].campaignId").value(invitedTo))
                .andExpect(jsonPath("$.attention[4].budgetMin").value(200_000))
                .andExpect(jsonPath("$.attention[4].budgetMax").value(400_000))
                .andExpect(jsonPath("$.attention[4].days").value(25))
                .andExpect(jsonPath("$.suggestedCampaigns", hasSize(2)))
                .andExpect(jsonPath("$.suggestedCampaigns[0].campaign.id").value(suggestedBeauty))
                .andExpect(jsonPath("$.suggestedCampaigns[0].brand.name").value("Noor Skincare"))
                .andExpect(jsonPath("$.suggestedCampaigns[0].closesInDays").value(25))
                .andExpect(jsonPath("$.suggestedCampaigns[1].campaign.id").value(suggestedFood))
                .andReturn().getResponse().getContentAsString();
        List<Map<String, Object>> work = JsonPath.read(body, "$.attention[1,2]");
        assertThat(work).extracting(row -> row.get("kind")).containsExactlyInAnyOrder("deliverable_due", "changes_requested");
        assertThat(work).allSatisfy(row -> assertThat(row).containsEntry("days", 5).containsEntry("dueDate", TODAY.plusDays(20).toString()));
        assertThat(work).filteredOn(row -> row.get("kind").equals("changes_requested")).singleElement()
                .satisfies(row -> assertThat(row).containsEntry("deliverableId", redo).containsEntry("actorName", "Noor Skincare"));
        assertThat(body).doesNotContain("Not mine").doesNotContain("Sara Travels").doesNotContain("Hidden brand")
                .doesNotContain("Another niche").doesNotContain("Closed already");
    }

    @Test
    @DisplayName("FR-03: each dashboard is for its own role; the other role gets 403 and a request with no user 401")
    void wrongRoleIsRefused() throws Exception {
        Account brand = approved("BRAND", "Zain Cafe");
        Account creator = approved("CREATOR", "Ali Eats");

        dashboard(brand, "creator").andExpect(status().isForbidden());
        dashboard(creator, "brand").andExpect(status().isForbidden());
        dashboard(new Account(null, adminAuth()), "brand").andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/me/dashboard/brand")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/me/dashboard/creator")).andExpect(status().isUnauthorized());

        // A new account has an empty dashboard, not an error.
        dashboard(brand, "brand").andExpect(status().isOk()).andExpect(jsonPath("$.stats.owed").value(0))
                .andExpect(jsonPath("$.attention", hasSize(0))).andExpect(jsonPath("$.campaigns", hasSize(0)));
        dashboard(creator, "creator").andExpect(status().isOk()).andExpect(jsonPath("$.stats.owedToYou").value(0))
                .andExpect(jsonPath("$.stats.invitationFrom").doesNotExist())
                .andExpect(jsonPath("$.attention", hasSize(0))).andExpect(jsonPath("$.suggestedCampaigns", hasSize(0)));
    }
}
