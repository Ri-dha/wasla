package iq.wasla.reports;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;

import iq.wasla.campaigns.TestClock;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** THE-39 RP-01: the brand's report, each number against deals taken through real moves over two months. */
class BrandReportIT extends ReportsIntegrationTest {

    private static final String PATH = "me/reports/brand";

    @Test
    @DisplayName("FR-25, FR-03: spend is the brand's confirmed payments in the range, a cancelled deal's included and a closed payment left out, with a row per campaign and per creator and nothing of another brand")
    void everyNumber() throws Exception {
        twoMonthsOfDeals();

        report(brand, PATH, bothMonths()).andExpect(status().isOk())
                .andExpect(jsonPath("$.range.period").value("custom"))
                .andExpect(jsonPath("$.range.from").value(M0.atDay(1).toString()))
                .andExpect(jsonPath("$.range.to").value(M1.atEndOfMonth().toString()))
                .andExpect(jsonPath("$.summary.spend").value(700_001))
                .andExpect(jsonPath("$.summary.paymentsConfirmed").value(5))
                .andExpect(jsonPath("$.summary.dealsStarted").value(3))
                .andExpect(jsonPath("$.summary.dealsCompleted").value(2))
                .andExpect(jsonPath("$.summary.postsApproved").value(2))
                .andExpect(jsonPath("$.spendByMonth", hasSize(2)))
                .andExpect(jsonPath("$.spendByMonth[0].month").value(M0.toString()))
                .andExpect(jsonPath("$.spendByMonth[0].amount").value(150_000))
                .andExpect(jsonPath("$.spendByMonth[1].month").value(M1.toString()))
                .andExpect(jsonPath("$.spendByMonth[1].amount").value(550_001))
                .andExpect(jsonPath("$.byCampaign", hasSize(2)))
                .andExpect(jsonPath("$.byCampaign[0].campaignId").value(campaignB))
                .andExpect(jsonPath("$.byCampaign[0].title").value("Second"))
                .andExpect(jsonPath("$.byCampaign[0].state").value("open"))
                .andExpect(jsonPath("$.byCampaign[0].creators").value(2))
                .andExpect(jsonPath("$.byCampaign[0].postsApproved").value(1))
                .andExpect(jsonPath("$.byCampaign[0].postsTotal").value(2))
                .andExpect(jsonPath("$.byCampaign[0].spend").value(400_001))
                .andExpect(jsonPath("$.byCampaign[1].campaignId").value(campaignA))
                .andExpect(jsonPath("$.byCampaign[1].creators").value(1))
                .andExpect(jsonPath("$.byCampaign[1].postsApproved").value(1))
                .andExpect(jsonPath("$.byCampaign[1].postsTotal").value(1))
                .andExpect(jsonPath("$.byCampaign[1].spend").value(300_000))
                .andExpect(jsonPath("$.totals.creators").value(2))
                .andExpect(jsonPath("$.totals.postsApproved").value(2))
                .andExpect(jsonPath("$.totals.postsTotal").value(3))
                .andExpect(jsonPath("$.totals.spend").value(700_001))
                .andExpect(jsonPath("$.byCreator", hasSize(2)))
                .andExpect(jsonPath("$.byCreator[0].creator.displayName").value("Ali Eats"))
                .andExpect(jsonPath("$.byCreator[0].creator.deleted").value(false))
                .andExpect(jsonPath("$.byCreator[0].deals").value(2))
                .andExpect(jsonPath("$.byCreator[0].paid").value(500_000))
                .andExpect(jsonPath("$.byCreator[0].delivered").value(1))
                .andExpect(jsonPath("$.byCreator[0].onTime").value(1))
                .andExpect(jsonPath("$.byCreator[0].revisionsUsed").value(1))
                .andExpect(jsonPath("$.byCreator[1].creator.displayName").value("Sara Travels"))
                .andExpect(jsonPath("$.byCreator[1].deals").value(1))
                .andExpect(jsonPath("$.byCreator[1].paid").value(200_001))
                .andExpect(jsonPath("$.byCreator[1].delivered").value(1))
                .andExpect(jsonPath("$.byCreator[1].onTime").value(0))
                .andExpect(jsonPath("$.byCreator[1].revisionsUsed").value(0));

        report(otherBrand, PATH, bothMonths()).andExpect(status().isOk())
                .andExpect(jsonPath("$.summary.spend").value(50_000))
                .andExpect(jsonPath("$.summary.dealsStarted").value(2))
                .andExpect(jsonPath("$.byCampaign", hasSize(1)))
                .andExpect(jsonPath("$.byCampaign[0].title").value("Theirs"));
    }

    @Test
    @DisplayName("RP-09, FR-03: views, engagement and cost per 1,000 views come from each post's latest numbers, by the day the post was approved; a post without numbers counts in no total, and another brand sees none")
    void postNumbers() throws Exception {
        twoMonthsOfDeals();
        String aliPost = one("select x.id::text from deliverables x join deals d on d.id = x.deal_id"
                + " where d.campaign_id = ?::uuid and x.state = 'APPROVED'", String.class, campaignA);
        String saraPost = one("select x.id::text from deliverables x join deals d on d.id = x.deal_id"
                + " where d.campaign_id = ?::uuid and x.state = 'APPROVED'", String.class, campaignB);
        // Approved with no connected account: the post has a reason and no numbers.
        org.assertj.core.api.Assertions.assertThat(one("select unavailable from post_stats where deliverable_id = ?::uuid",
                String.class, saraPost)).isEqualTo("NO_ACCOUNT");
        numbers(aliPost, M0.atDay(21), M0.atDay(23), 25_000, 1_000, 100);
        numbers(aliPost, M0.atDay(21), M0.atDay(24), 40_000, 2_000, 400);

        report(brand, PATH, bothMonths()).andExpect(status().isOk())
                .andExpect(jsonPath("$.summary.views").value(40_000))
                .andExpect(jsonPath("$.summary.avgEngagement").value(6.0))
                .andExpect(jsonPath("$.summary.costPerThousandViews").value(17_500))
                .andExpect(jsonPath("$.byCampaign[0].campaignId").value(campaignB))
                .andExpect(jsonPath("$.byCampaign[0].views").value(nullValue()))
                .andExpect(jsonPath("$.byCampaign[0].engagement").value(nullValue()))
                .andExpect(jsonPath("$.byCampaign[0].costPerThousandViews").value(nullValue()))
                .andExpect(jsonPath("$.byCampaign[1].campaignId").value(campaignA))
                .andExpect(jsonPath("$.byCampaign[1].views").value(40_000))
                .andExpect(jsonPath("$.byCampaign[1].engagement").value(6.0))
                .andExpect(jsonPath("$.byCampaign[1].costPerThousandViews").value(7_500))
                .andExpect(jsonPath("$.totals.views").value(40_000))
                .andExpect(jsonPath("$.totals.engagement").value(6.0))
                .andExpect(jsonPath("$.totals.costPerThousandViews").value(17_500))
                .andExpect(jsonPath("$.byCreator[0].creator.displayName").value("Ali Eats"))
                .andExpect(jsonPath("$.byCreator[0].views").value(40_000))
                .andExpect(jsonPath("$.byCreator[0].engagement").value(6.0))
                .andExpect(jsonPath("$.byCreator[0].costPerThousandViews").value(12_500))
                .andExpect(jsonPath("$.byCreator[1].views").value(nullValue()))
                .andExpect(jsonPath("$.byCreator[1].engagement").value(nullValue()))
                .andExpect(jsonPath("$.byCreator[1].costPerThousandViews").value(nullValue()));

        numbers(saraPost, M1.atDay(18), M1.atDay(20), 10_000, 900, 100);

        report(brand, PATH, bothMonths()).andExpect(status().isOk())
                .andExpect(jsonPath("$.summary.views").value(50_000))
                .andExpect(jsonPath("$.summary.avgEngagement").value(6.8))
                .andExpect(jsonPath("$.summary.costPerThousandViews").value(14_000))
                .andExpect(jsonPath("$.byCampaign[0].views").value(10_000))
                .andExpect(jsonPath("$.byCampaign[0].engagement").value(10.0))
                .andExpect(jsonPath("$.byCampaign[0].costPerThousandViews").value(40_000))
                .andExpect(jsonPath("$.byCreator[1].views").value(10_000));
        // Views count where the post was approved, spend where the payment was confirmed.
        report(brand, PATH, custom(M0.atDay(1), M0.atEndOfMonth())).andExpect(status().isOk())
                .andExpect(jsonPath("$.summary.views").value(40_000))
                .andExpect(jsonPath("$.summary.costPerThousandViews").value(3_750))
                .andExpect(jsonPath("$.byCampaign[?(@.title == 'Second')].views").value(contains(nullValue())));
        report(brand, PATH, custom(M1.atDay(1), M1.atEndOfMonth())).andExpect(status().isOk())
                .andExpect(jsonPath("$.summary.views").value(10_000))
                .andExpect(jsonPath("$.summary.costPerThousandViews").value(55_000));
        report(brand, PATH, bothMonths("platform", "tiktok")).andExpect(status().isOk())
                .andExpect(jsonPath("$.summary.views").value(10_000));

        // A post read with no views yet: counted as 0 views, with no rate and no cost.
        numbers(saraPost, M1.atDay(18), M1.atDay(21), 0, 0, 0);
        report(brand, PATH, custom(M1.atDay(1), M1.atEndOfMonth())).andExpect(status().isOk())
                .andExpect(jsonPath("$.summary.views").value(0))
                .andExpect(jsonPath("$.summary.avgEngagement").value(nullValue()))
                .andExpect(jsonPath("$.summary.costPerThousandViews").value(nullValue()));

        report(otherBrand, PATH, bothMonths()).andExpect(status().isOk())
                .andExpect(jsonPath("$.summary.views").value(nullValue()))
                .andExpect(jsonPath("$.summary.costPerThousandViews").value(nullValue()))
                .andExpect(jsonPath("$.byCampaign[0].views").value(nullValue()))
                .andExpect(jsonPath("$.byCreator[*].views", everyItem(nullValue())));
    }

    @Test
    @DisplayName("FR-25: a payment counts in the month it was confirmed in Baghdad: 23:30 UTC on a month's last day belongs to the next month")
    void monthsAreBaghdadMonths() throws Exception {
        twoMonthsOfDeals();

        report(brand, PATH, custom(M0.atDay(1), M0.atEndOfMonth())).andExpect(status().isOk())
                .andExpect(jsonPath("$.summary.spend").value(150_000))
                .andExpect(jsonPath("$.summary.paymentsConfirmed").value(1))
                .andExpect(jsonPath("$.summary.dealsStarted").value(1))
                .andExpect(jsonPath("$.summary.dealsCompleted").value(0))
                .andExpect(jsonPath("$.summary.postsApproved").value(1))
                .andExpect(jsonPath("$.spendByMonth", hasSize(1)))
                .andExpect(jsonPath("$.byCampaign", hasSize(2)))
                .andExpect(jsonPath("$.byCampaign[0].title").value("First"))
                .andExpect(jsonPath("$.byCampaign[0].spend").value(150_000))
                .andExpect(jsonPath("$.byCampaign[1].spend").value(0))
                .andExpect(jsonPath("$.byCampaign[1].postsApproved").value(0))
                .andExpect(jsonPath("$.byCampaign[1].postsTotal").value(2));
        report(brand, PATH, custom(M0.atEndOfMonth(), M0.atEndOfMonth())).andExpect(status().isOk())
                .andExpect(jsonPath("$.summary.spend").value(0));
        report(brand, PATH, custom(M1.atDay(1), M1.atDay(1))).andExpect(status().isOk())
                .andExpect(jsonPath("$.summary.spend").value(150_000))
                .andExpect(jsonPath("$.summary.dealsCompleted").value(1));
        report(brand, PATH, custom(M1.atDay(1), M1.atEndOfMonth())).andExpect(status().isOk())
                .andExpect(jsonPath("$.summary.spend").value(550_001))
                .andExpect(jsonPath("$.summary.paymentsConfirmed").value(4))
                .andExpect(jsonPath("$.summary.dealsStarted").value(2))
                .andExpect(jsonPath("$.summary.dealsCompleted").value(2))
                .andExpect(jsonPath("$.summary.postsApproved").value(1));
    }

    @Test
    @DisplayName("the named periods follow today in Baghdad, the last 6 months by default, and every month of the range is listed, empty ones too")
    void periods() throws Exception {
        twoMonthsOfDeals();

        report(brand, PATH).andExpect(status().isOk())
                .andExpect(jsonPath("$.range.period").value("last_6_months"))
                .andExpect(jsonPath("$.range.from").value(M1.minusMonths(5).atDay(1).toString()))
                .andExpect(jsonPath("$.range.to").value(M1.atEndOfMonth().toString()))
                .andExpect(jsonPath("$.summary.spend").value(700_001))
                .andExpect(jsonPath("$.spendByMonth", hasSize(6)))
                .andExpect(jsonPath("$.spendByMonth[0].amount").value(0))
                .andExpect(jsonPath("$.spendByMonth[4].amount").value(150_000))
                .andExpect(jsonPath("$.spendByMonth[5].amount").value(550_001));
        report(brand, PATH, "period", "this_month").andExpect(status().isOk())
                .andExpect(jsonPath("$.range.from").value(M1.atDay(1).toString()))
                .andExpect(jsonPath("$.summary.spend").value(550_001));
        report(brand, PATH, "period", "this_year").andExpect(status().isOk())
                .andExpect(jsonPath("$.range.from").value(M1.getYear() + "-01-01"))
                .andExpect(jsonPath("$.range.to").value(M1.getYear() + "-12-31"))
                .andExpect(jsonPath("$.spendByMonth", hasSize(12)))
                .andExpect(jsonPath("$.summary.spend").value(M0.getYear() == M1.getYear() ? 700_001 : 550_001));
        // At 00:30 on the 1st in Baghdad it is still the month before in UTC.
        TestClock.setBaghdad(M1.plusMonths(1).atDay(1) + "T00:30:00");
        report(brand, PATH, "period", "this_month").andExpect(status().isOk())
                .andExpect(jsonPath("$.range.from").value(M1.plusMonths(1).atDay(1).toString()))
                .andExpect(jsonPath("$.summary.spend").value(0));

        refused(report(brand, PATH, "period", "last_year"), 400, "validation_failed");
        refused(report(brand, PATH, "period", "custom"), 400, "validation_failed");
        refused(report(brand, PATH, custom(M1.atDay(2), M1.atDay(1))), 400, "validation_failed");
        refused(report(brand, PATH, custom(M0.atDay(1), M0.plusMonths(24).atDay(1))), 400, "validation_failed");
        report(brand, PATH, custom(M0.atDay(1), M0.plusMonths(23).atEndOfMonth())).andExpect(status().isOk())
                .andExpect(jsonPath("$.spendByMonth", hasSize(24)));
    }

    @Test
    @DisplayName("the campaign and platform filters keep the report to those deals, and another brand's campaign matches nothing")
    void filters() throws Exception {
        twoMonthsOfDeals();

        report(brand, PATH, bothMonths("campaignId", campaignA)).andExpect(status().isOk())
                .andExpect(jsonPath("$.summary.spend").value(300_000))
                .andExpect(jsonPath("$.summary.dealsStarted").value(1))
                .andExpect(jsonPath("$.byCampaign", hasSize(1)))
                .andExpect(jsonPath("$.totals.creators").value(1))
                .andExpect(jsonPath("$.byCreator", hasSize(1)))
                .andExpect(jsonPath("$.byCreator[0].deals").value(1))
                .andExpect(jsonPath("$.byCreator[0].paid").value(300_000));
        report(brand, PATH, bothMonths("platform", "tiktok")).andExpect(status().isOk())
                .andExpect(jsonPath("$.summary.spend").value(400_001))
                .andExpect(jsonPath("$.summary.postsApproved").value(1))
                .andExpect(jsonPath("$.byCampaign", hasSize(1)))
                .andExpect(jsonPath("$.byCampaign[0].title").value("Second"))
                .andExpect(jsonPath("$.byCreator", hasSize(2)))
                .andExpect(jsonPath("$.byCreator[1].creator.displayName").value("Ali Eats"))
                .andExpect(jsonPath("$.byCreator[1].paid").value(200_000))
                .andExpect(jsonPath("$.byCreator[1].delivered").value(0));
        report(brand, PATH, bothMonths("platform", "instagram")).andExpect(status().isOk())
                .andExpect(jsonPath("$.summary.spend").value(300_000));
        report(brand, PATH, bothMonths("platform", "youtube", "campaignId", campaignA)).andExpect(status().isOk())
                .andExpect(jsonPath("$.summary.spend").value(0))
                .andExpect(jsonPath("$.byCampaign", hasSize(0)));
        for (String foreign : new String[] {campaignC, UUID.randomUUID().toString()}) {
            report(brand, PATH, bothMonths("campaignId", foreign)).andExpect(status().isOk())
                    .andExpect(jsonPath("$.summary.spend").value(0))
                    .andExpect(jsonPath("$.byCampaign", hasSize(0)))
                    .andExpect(jsonPath("$.byCreator", hasSize(0)));
        }
        refused(report(brand, PATH, "platform", "facebook"), 400, "validation_failed");
        refused(report(brand, PATH, "campaignId", "not-an-id"), 400, "validation_failed");
    }

    @Test
    @DisplayName("FR-03: only a brand reads the brand report; a deleted creator stays in it under the name kept on the deal")
    void rolesAndADeletedCreator() throws Exception {
        Account zain = approved("BRAND", "Zain Cafe");
        Account gone = approved("CREATOR", "Gone Creator");
        finish(zain, gone, activeDeal(zain, gone));
        deleteAccount(gone, PASSWORD).andExpect(status().isNoContent());

        report(zain, PATH).andExpect(status().isOk())
                .andExpect(jsonPath("$.summary.spend").value(250_000))
                .andExpect(jsonPath("$.byCreator", hasSize(1)))
                .andExpect(jsonPath("$.byCreator[0].creator.displayName").value("Gone Creator"))
                .andExpect(jsonPath("$.byCreator[0].creator.deleted").value(true))
                .andExpect(jsonPath("$.byCreator[0].paid").value(250_000));

        report(null, PATH).andExpect(status().isUnauthorized());
        report(approved("CREATOR", "Ali Eats"), PATH).andExpect(status().isForbidden());
        report(admin("Huda Admin"), PATH).andExpect(status().isForbidden());
    }
}
