package iq.wasla.reports;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** THE-39 RP-10 in part: one campaign's report for its brand, without the platform numbers. */
class CampaignReportIT extends ReportsIntegrationTest {

    private static String path(String campaignId) {
        return "me/reports/campaigns/" + campaignId;
    }

    @Test
    @DisplayName("FR-25, FR-03: spend against agreed, the funnel from applications to approved posts, the posts with their links and the payments per creator; another brand's campaign answers 404")
    void everyNumber() throws Exception {
        Account brand = approved("BRAND", "Zain Cafe");
        Account ali = approved("CREATOR", "Ali Eats");
        Account sara = approved("CREATOR", "Sara Travels");
        Account noor = approved("CREATOR", "Noor Style");
        Account omar = approved("CREATOR", "Omar Tech");
        Account zed = approved("CREATOR", "Zed Films");
        Account huda = approved("CREATOR", "Huda Bakes");
        Account late = approved("CREATOR", "Late Comer");
        Account otherBrand = approved("BRAND", "Other Brand");
        Account admin = admin("Huda Admin");
        String campaign = campaign(brand, "Eid sweets box", M0.atDay(2), TODAY.plusDays(10), "INSTAGRAM", "REEL");

        on(M0.atDay(5));
        String aliDeal = dealBetween(brand, ali, campaign, 300_000);
        lock(brand, ali, aliDeal);
        decide(brand, applied(sara, campaign), "shortlist").andExpect(status().isOk());
        decide(brand, applied(noor, campaign), "reject").andExpect(status().isOk());
        withdraw(omar, applied(omar, campaign)).andExpect(status().isOk());
        invited(brand, campaign, huda);
        String zedDeal = dealBetween(brand, zed, campaign, 200_000);
        lock(brand, zed, zedDeal);
        // A deal that was never signed is no part of the report.
        cancel(late, dealBetween(brand, late, campaign, 900_000)).andExpect(status().isOk());

        pay(brand, ali, payment(aliDeal, 1), M0.atDay(10), M0.atDay(11));
        on(M0.atDay(14));
        submit(ali, deliverable(aliDeal, 1)).andExpect(status().isOk());
        approve(brand, deliverable(aliDeal, 1)).andExpect(status().isOk());
        // Due a week after the deal opened: marked two days late and not confirmed.
        on(M0.atDay(14));
        markPaid(brand, payment(zedDeal, 1)).andExpect(status().isOk());

        report(brand, path(campaign)).andExpect(status().isOk())
                .andExpect(jsonPath("$.campaign.id").value(campaign))
                .andExpect(jsonPath("$.campaign.title").value("Eid sweets box"))
                .andExpect(jsonPath("$.campaign.platforms[0]").value("instagram"))
                .andExpect(jsonPath("$.creators").value(2))
                .andExpect(jsonPath("$.ranFrom").value(M0.atDay(2).toString()))
                .andExpect(jsonPath("$.ranTo").value(TODAY.plusDays(20).toString()))
                .andExpect(jsonPath("$.summary.spend").value(150_000))
                .andExpect(jsonPath("$.summary.agreed").value(500_000))
                .andExpect(jsonPath("$.summary.posts").value(1))
                .andExpect(jsonPath("$.funnel.applications").value(5))
                .andExpect(jsonPath("$.funnel.shortlisted").value(1))
                .andExpect(jsonPath("$.funnel.dealsSigned").value(2))
                .andExpect(jsonPath("$.funnel.postsApproved").value(1))
                .andExpect(jsonPath("$.posts", hasSize(1)))
                .andExpect(jsonPath("$.posts[0].deliverableId").value(deliverable(aliDeal, 1)))
                .andExpect(jsonPath("$.posts[0].creator.displayName").value("Ali Eats"))
                .andExpect(jsonPath("$.posts[0].title").value("1 reel"))
                .andExpect(jsonPath("$.posts[0].type").value("reel"))
                .andExpect(jsonPath("$.posts[0].platform").value("instagram"))
                .andExpect(jsonPath("$.posts[0].postUrl").value(REEL_LINK))
                .andExpect(jsonPath("$.posts[0].postedAt").exists())
                .andExpect(jsonPath("$.payments", hasSize(2)))
                .andExpect(jsonPath("$.payments[0].creator.displayName").value("Ali Eats"))
                .andExpect(jsonPath("$.payments[0].agreed").value(300_000))
                .andExpect(jsonPath("$.payments[0].confirmed").value(150_000))
                .andExpect(jsonPath("$.payments[0].paidOnTime").value(1))
                .andExpect(jsonPath("$.payments[0].paymentsTotal").value(2))
                .andExpect(jsonPath("$.payments[1].creator.displayName").value("Zed Films"))
                .andExpect(jsonPath("$.payments[1].agreed").value(200_000))
                .andExpect(jsonPath("$.payments[1].confirmed").value(0))
                .andExpect(jsonPath("$.payments[1].paidOnTime").value(0))
                .andExpect(jsonPath("$.payments[1].paymentsTotal").value(2));

        refused(report(otherBrand, path(campaign)), 404, "campaign_not_found");
        refused(report(brand, path(UUID.randomUUID().toString())), 404, "campaign_not_found");
        refused(report(brand, path("not-an-id")), 404, "campaign_not_found");
        report(ali, path(campaign)).andExpect(status().isForbidden());
        report(admin, path(campaign)).andExpect(status().isForbidden());
        report(null, path(campaign)).andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("RP-10, FR-03: views, likes and comments, cost per 1,000 views against the brand's own, views gained on day 1 to 7, a row of numbers per post with the reason where there are none, and the latest read")
    void postNumbers() throws Exception {
        Account brand = approved("BRAND", "Zain Cafe");
        Account ali = approved("CREATOR", "Ali Eats");
        Account zed = approved("CREATOR", "Zed Films");
        Account noor = approved("CREATOR", "Noor Style");
        Account sara = approved("CREATOR", "Sara Travels");
        Account otherBrand = approved("BRAND", "Other Brand");
        String campaign = campaign(brand, "Eid sweets box", M0.atDay(2), TODAY.plusDays(10), "INSTAGRAM", "REEL");
        String earlier = campaign(brand, "Ramadan table", M0.atDay(2), TODAY.plusDays(10), "INSTAGRAM", "REEL");

        on(M0.atDay(5));
        String aliDeal = dealBetween(brand, ali, campaign, 300_000);
        lock(brand, ali, aliDeal);
        String zedDeal = dealBetween(brand, zed, campaign, 200_000);
        lock(brand, zed, zedDeal);
        String noorDeal = dealBetween(brand, noor, campaign, 100_000);
        lock(brand, noor, noorDeal);
        String saraDeal = dealBetween(brand, sara, earlier, 200_000);
        lock(brand, sara, saraDeal);
        pay(brand, ali, payment(aliDeal, 1), M0.atDay(10), M0.atDay(11));
        pay(brand, sara, payment(saraDeal, 1), M0.atDay(10), M0.atDay(11));
        on(M0.atDay(14));
        deliver(brand, ali, aliDeal);
        deliver(brand, zed, zedDeal);
        deliver(brand, noor, noorDeal);
        deliver(brand, sara, saraDeal);
        String aliPost = deliverable(aliDeal, 1);
        String zedPost = deliverable(zedDeal, 1);
        // Ali's went up on the 13th: read on days 1, 2, 3 and 5 after.
        numbers(aliPost, M0.atDay(13), M0.atDay(14), 1_000, 50, 5);
        numbers(aliPost, M0.atDay(13), M0.atDay(15), 1_800, 90, 10);
        numbers(aliPost, M0.atDay(13), M0.atDay(16), 2_400, 150, 30);
        numbers(aliPost, M0.atDay(13), M0.atDay(18), 3_000, 200, 40);
        // Zed's went up on the 14th: read that day and on days 1 and 2 after.
        numbers(zedPost, M0.atDay(14), M0.atDay(14), 500, 20, 2);
        numbers(zedPost, M0.atDay(14), M0.atDay(15), 900, 60, 10);
        numbers(zedPost, M0.atDay(14), M0.atDay(16), 1_500, 100, 20);
        numbers(deliverable(saraDeal, 1), M0.atDay(13), M0.atDay(20), 5_500, 300, 30);

        report(brand, path(campaign)).andExpect(status().isOk())
                .andExpect(jsonPath("$.summary.spend").value(150_000))
                .andExpect(jsonPath("$.summary.posts").value(3))
                .andExpect(jsonPath("$.summary.views").value(4_500))
                .andExpect(jsonPath("$.summary.likesAndComments").value(360))
                .andExpect(jsonPath("$.summary.engagement").value(8.0))
                .andExpect(jsonPath("$.summary.costPerThousandViews").value(33_333))
                // 250,000 confirmed over the 10,000 views of both campaigns.
                .andExpect(jsonPath("$.summary.brandAvgCostPerThousandViews").value(25_000))
                .andExpect(jsonPath("$.viewsByDay", contains(1_900, 1_400, 600, 0, 0, 0, 0)))
                .andExpect(jsonPath("$.metricsReadAt").value(M0.atDay(18).atTime(0, 30) + ":00Z"))
                .andExpect(jsonPath("$.posts", hasSize(3)))
                .andExpect(jsonPath("$.posts[0].creator.displayName").value("Ali Eats"))
                .andExpect(jsonPath("$.posts[0].views").value(3_000))
                .andExpect(jsonPath("$.posts[0].likes").value(200))
                .andExpect(jsonPath("$.posts[0].comments").value(40))
                .andExpect(jsonPath("$.posts[0].engagement").value(8.0))
                .andExpect(jsonPath("$.posts[0].unavailable").value(nullValue()))
                .andExpect(jsonPath("$.posts[1].creator.displayName").value("Zed Films"))
                .andExpect(jsonPath("$.posts[1].views").value(1_500))
                .andExpect(jsonPath("$.posts[1].engagement").value(8.0))
                .andExpect(jsonPath("$.posts[2].creator.displayName").value("Noor Style"))
                .andExpect(jsonPath("$.posts[2].views").value(nullValue()))
                .andExpect(jsonPath("$.posts[2].likes").value(nullValue()))
                .andExpect(jsonPath("$.posts[2].engagement").value(nullValue()))
                .andExpect(jsonPath("$.posts[2].unavailable").value("no_account"));

        asSystem("update post_stats set unavailable = 'NOT_FOUND' where deliverable_id = ?::uuid", deliverable(noorDeal, 1));
        report(brand, path(campaign)).andExpect(jsonPath("$.posts[2].unavailable").value("not_found"));
        asSystem("update post_stats set unavailable = 'DISCONNECTED' where deliverable_id = ?::uuid", deliverable(noorDeal, 1));
        report(brand, path(campaign)).andExpect(jsonPath("$.posts[2].unavailable").value("disconnected"));

        report(brand, path(earlier)).andExpect(status().isOk())
                .andExpect(jsonPath("$.summary.views").value(5_500))
                .andExpect(jsonPath("$.summary.costPerThousandViews").value(18_182))
                .andExpect(jsonPath("$.summary.brandAvgCostPerThousandViews").value(25_000))
                .andExpect(jsonPath("$.viewsByDay", contains(0, 0, 0, 0, 0, 0, 0)));
        refused(report(otherBrand, path(campaign)), 404, "campaign_not_found");
    }

    @Test
    @DisplayName("a campaign nobody applied to reports zeros, and a draft has no start day")
    void emptyCampaign() throws Exception {
        Account brand = approved("BRAND", "Zain Cafe");
        Spec spec = new Spec();
        spec.state = "DRAFT";
        String draft = campaign(brand, spec);

        report(brand, path(draft)).andExpect(status().isOk())
                .andExpect(jsonPath("$.campaign.state").value("draft"))
                .andExpect(jsonPath("$.creators").value(0))
                .andExpect(jsonPath("$.ranFrom").doesNotExist())
                .andExpect(jsonPath("$.ranTo").value(TODAY.plusDays(20).toString()))
                .andExpect(jsonPath("$.summary.spend").value(0))
                .andExpect(jsonPath("$.summary.agreed").value(0))
                .andExpect(jsonPath("$.funnel.applications").value(0))
                .andExpect(jsonPath("$.summary.views").value(nullValue()))
                .andExpect(jsonPath("$.summary.brandAvgCostPerThousandViews").value(nullValue()))
                .andExpect(jsonPath("$.viewsByDay", hasSize(7)))
                .andExpect(jsonPath("$.metricsReadAt").value(nullValue()))
                .andExpect(jsonPath("$.posts", hasSize(0)))
                .andExpect(jsonPath("$.payments", hasSize(0)));
    }
}
