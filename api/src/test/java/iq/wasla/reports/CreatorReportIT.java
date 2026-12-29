package iq.wasla.reports;

import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.temporal.ChronoUnit;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** THE-39 RP-02: the creator's report, each number against deals taken through real moves over two months. */
class CreatorReportIT extends ReportsIntegrationTest {

    private static final String PATH = "me/reports/creator";

    @Test
    @DisplayName("FR-25, FR-03: earned is the creator's confirmed payments in the range; owed and overdue are what is unconfirmed today; lateness of deliveries and payments is counted in Baghdad days")
    void everyNumber() throws Exception {
        twoMonthsOfDeals();

        report(sara, PATH, bothMonths()).andExpect(status().isOk())
                .andExpect(jsonPath("$.range.period").value("custom"))
                .andExpect(jsonPath("$.summary.earned").value(200_001))
                .andExpect(jsonPath("$.summary.paymentsConfirmed").value(2))
                .andExpect(jsonPath("$.summary.stillOwed").value(500_000))
                .andExpect(jsonPath("$.summary.overdue").value(250_000))
                .andExpect(jsonPath("$.summary.dealsTotal").value(2))
                .andExpect(jsonPath("$.summary.dealsCompleted").value(1))
                .andExpect(jsonPath("$.summary.brands").value(2))
                .andExpect(jsonPath("$.summary.delivered").value(1))
                .andExpect(jsonPath("$.summary.deliveredOnTime").value(0))
                // Marked paid 12 days after the start and 6 after the approval; 5 and 4 days past the due dates.
                .andExpect(jsonPath("$.summary.avgDaysToBePaid").value(9))
                .andExpect(jsonPath("$.summary.avgDaysLate").value(5))
                .andExpect(jsonPath("$.earningsByMonth", hasSize(2)))
                .andExpect(jsonPath("$.earningsByMonth[0].amount").value(0))
                .andExpect(jsonPath("$.earningsByMonth[1].month").value(M1.toString()))
                .andExpect(jsonPath("$.earningsByMonth[1].amount").value(200_001))
                .andExpect(jsonPath("$.byBrand", hasSize(2)))
                .andExpect(jsonPath("$.byBrand[0].brand.name").value("Other Brand"))
                .andExpect(jsonPath("$.byBrand[0].deals").value(1))
                .andExpect(jsonPath("$.byBrand[0].agreed").value(500_000))
                .andExpect(jsonPath("$.byBrand[0].confirmed").value(0))
                .andExpect(jsonPath("$.byBrand[0].stillOwed").value(500_000))
                .andExpect(jsonPath("$.byBrand[0].paymentsPaid").value(0))
                .andExpect(jsonPath("$.byBrand[1].brand.name").value("Zain Cafe"))
                .andExpect(jsonPath("$.byBrand[1].brand.deleted").value(false))
                .andExpect(jsonPath("$.byBrand[1].deals").value(1))
                .andExpect(jsonPath("$.byBrand[1].agreed").value(200_001))
                .andExpect(jsonPath("$.byBrand[1].confirmed").value(200_001))
                .andExpect(jsonPath("$.byBrand[1].stillOwed").value(0))
                .andExpect(jsonPath("$.byBrand[1].paidOnTime").value(0))
                .andExpect(jsonPath("$.byBrand[1].paymentsPaid").value(2))
                .andExpect(jsonPath("$.totals.deals").value(2))
                .andExpect(jsonPath("$.totals.agreed").value(700_001))
                .andExpect(jsonPath("$.totals.confirmed").value(200_001))
                .andExpect(jsonPath("$.totals.stillOwed").value(500_000))
                .andExpect(jsonPath("$.totals.paidOnTime").value(0))
                .andExpect(jsonPath("$.totals.paymentsPaid").value(2))
                .andExpect(jsonPath("$.posts", hasSize(1)))
                .andExpect(jsonPath("$.posts[0].title").value("1 video"))
                .andExpect(jsonPath("$.posts[0].type").value("video"))
                .andExpect(jsonPath("$.posts[0].platform").value("tiktok"))
                .andExpect(jsonPath("$.posts[0].brand.name").value("Zain Cafe"))
                .andExpect(jsonPath("$.posts[0].postedAt").exists());

        // Before the first payment's due date nothing is overdue yet.
        on(M1.atDay(9));
        report(sara, PATH, bothMonths()).andExpect(jsonPath("$.summary.stillOwed").value(500_000))
                .andExpect(jsonPath("$.summary.overdue").value(0));
    }

    @Test
    @DisplayName("FR-25: a deal settled as cancelled keeps what was confirmed as earned, and its closed payment is neither owed nor overdue nor paid")
    void cancelledDealAndClosedPayment() throws Exception {
        twoMonthsOfDeals();
        long waited = 5 + ChronoUnit.DAYS.between(M0.atDay(22), M1.atDay(1)) + 1 + 1;

        report(ali, PATH, bothMonths()).andExpect(status().isOk())
                .andExpect(jsonPath("$.summary.earned").value(550_000))
                .andExpect(jsonPath("$.summary.paymentsConfirmed").value(4))
                .andExpect(jsonPath("$.summary.stillOwed").value(50_000))
                .andExpect(jsonPath("$.summary.overdue").value(0))
                .andExpect(jsonPath("$.summary.dealsTotal").value(3))
                .andExpect(jsonPath("$.summary.dealsCompleted").value(1))
                .andExpect(jsonPath("$.summary.brands").value(2))
                .andExpect(jsonPath("$.summary.delivered").value(1))
                .andExpect(jsonPath("$.summary.deliveredOnTime").value(1))
                .andExpect(jsonPath("$.summary.avgDaysToBePaid").value((int) Math.round(waited / 4.0)))
                .andExpect(jsonPath("$.summary.avgDaysLate").value(0))
                .andExpect(jsonPath("$.byBrand", hasSize(2)))
                .andExpect(jsonPath("$.byBrand[0].brand.name").value("Zain Cafe"))
                .andExpect(jsonPath("$.byBrand[0].deals").value(2))
                .andExpect(jsonPath("$.byBrand[0].agreed").value(700_000))
                .andExpect(jsonPath("$.byBrand[0].confirmed").value(500_000))
                .andExpect(jsonPath("$.byBrand[0].stillOwed").value(0))
                .andExpect(jsonPath("$.byBrand[0].paidOnTime").value(3))
                .andExpect(jsonPath("$.byBrand[0].paymentsPaid").value(3))
                .andExpect(jsonPath("$.byBrand[1].brand.name").value("Other Brand"))
                .andExpect(jsonPath("$.byBrand[1].confirmed").value(50_000))
                .andExpect(jsonPath("$.byBrand[1].stillOwed").value(50_000));
    }

    @Test
    @DisplayName("FR-25: earnings fall in the month of the confirmation in Baghdad, and the platform filter keeps the report to deals with that platform")
    void monthsAndPlatform() throws Exception {
        twoMonthsOfDeals();

        report(ali, PATH, custom(M0.atDay(1), M0.atEndOfMonth())).andExpect(status().isOk())
                .andExpect(jsonPath("$.summary.earned").value(150_000))
                .andExpect(jsonPath("$.summary.dealsTotal").value(1))
                .andExpect(jsonPath("$.summary.dealsCompleted").value(0))
                .andExpect(jsonPath("$.summary.brands").value(1))
                .andExpect(jsonPath("$.byBrand[0].agreed").value(700_000))
                .andExpect(jsonPath("$.byBrand[0].confirmed").value(150_000))
                .andExpect(jsonPath("$.byBrand[0].paymentsPaid").value(1));
        report(ali, PATH, custom(M1.atDay(1), M1.atEndOfMonth())).andExpect(status().isOk())
                .andExpect(jsonPath("$.summary.earned").value(400_000))
                .andExpect(jsonPath("$.summary.dealsCompleted").value(1))
                .andExpect(jsonPath("$.summary.delivered").value(0))
                .andExpect(jsonPath("$.posts", hasSize(0)));
        report(ali, PATH).andExpect(status().isOk())
                .andExpect(jsonPath("$.range.period").value("last_6_months"))
                .andExpect(jsonPath("$.earningsByMonth", hasSize(6)))
                .andExpect(jsonPath("$.earningsByMonth[4].amount").value(150_000))
                .andExpect(jsonPath("$.earningsByMonth[5].amount").value(400_000));

        report(sara, PATH, bothMonths("platform", "instagram")).andExpect(status().isOk())
                .andExpect(jsonPath("$.summary.earned").value(0))
                .andExpect(jsonPath("$.summary.stillOwed").value(500_000))
                .andExpect(jsonPath("$.summary.avgDaysToBePaid").value(nullValue()))
                .andExpect(jsonPath("$.byBrand", hasSize(1)))
                .andExpect(jsonPath("$.posts", hasSize(0)));
        report(sara, PATH, bothMonths("platform", "tiktok")).andExpect(status().isOk())
                .andExpect(jsonPath("$.summary.earned").value(200_001))
                .andExpect(jsonPath("$.summary.stillOwed").value(0))
                .andExpect(jsonPath("$.byBrand", hasSize(1)))
                .andExpect(jsonPath("$.posts", hasSize(1)));
        refused(report(sara, PATH, "platform", "snapchat"), 400, "validation_failed");
        refused(report(sara, PATH, custom(M1.atDay(2), M1.atDay(1))), 400, "validation_failed");
    }

    @Test
    @DisplayName("RP-11, FR-03: views and engagement per sponsored post, how the post did against the creator's usual views on that platform, and whether the platform is connected; another creator sees none of it")
    void postNumbers() throws Exception {
        twoMonthsOfDeals();
        String aliPost = one("select x.id::text from deliverables x join deals d on d.id = x.deal_id"
                + " where d.campaign_id = ?::uuid and x.state = 'APPROVED'", String.class, campaignA);
        numbers(aliPost, M0.atDay(21), M0.atDay(23), 6_000, 300, 60);
        try {
            report(ali, PATH, bothMonths()).andExpect(status().isOk())
                    .andExpect(jsonPath("$.posts", hasSize(1)))
                    .andExpect(jsonPath("$.posts[0].views").value(6_000))
                    .andExpect(jsonPath("$.posts[0].engagement").value(6.0))
                    .andExpect(jsonPath("$.posts[0].unavailable").value(nullValue()))
                    .andExpect(jsonPath("$.posts[0].againstAverage").value(nullValue()))
                    .andExpect(jsonPath("$.posts[0].platformNotConnected").value(true));

            asSystem("""
                    insert into social_accounts (creator_profile_id, platform, platform_account_id, handle, connected_at, avg_views)
                    values (?::uuid, 'INSTAGRAM', ?, '@ali', now(), 5000)
                    """, creatorProfileId(ali), "report-" + java.util.UUID.randomUUID());
            report(ali, PATH, bothMonths()).andExpect(status().isOk())
                    .andExpect(jsonPath("$.posts[0].againstAverage").value(20))
                    .andExpect(jsonPath("$.posts[0].platformNotConnected").value(false));
            asSystem("update social_accounts set avg_views = 8000 where creator_profile_id = ?::uuid", creatorProfileId(ali));
            report(ali, PATH, bothMonths()).andExpect(jsonPath("$.posts[0].againstAverage").value(-25));
            asSystem("update social_accounts set avg_views = null where creator_profile_id = ?::uuid", creatorProfileId(ali));
            report(ali, PATH, bothMonths()).andExpect(jsonPath("$.posts[0].againstAverage").value(nullValue()))
                    .andExpect(jsonPath("$.posts[0].platformNotConnected").value(false));

            // Lost to the platform: the numbers already read stay, the comparison goes.
            asSystem("update social_accounts set avg_views = 5000, status = 'DISCONNECTED' where creator_profile_id = ?::uuid",
                    creatorProfileId(ali));
            report(ali, PATH, bothMonths()).andExpect(status().isOk())
                    .andExpect(jsonPath("$.posts[0].views").value(6_000))
                    .andExpect(jsonPath("$.posts[0].againstAverage").value(nullValue()))
                    .andExpect(jsonPath("$.posts[0].platformNotConnected").value(true));
        } finally {
            asSystem("delete from social_accounts where creator_profile_id = ?::uuid", creatorProfileId(ali));
        }

        report(sara, PATH, bothMonths()).andExpect(status().isOk())
                .andExpect(jsonPath("$.posts", hasSize(1)))
                .andExpect(jsonPath("$.posts[0].platform").value("tiktok"))
                .andExpect(jsonPath("$.posts[0].views").value(nullValue()))
                .andExpect(jsonPath("$.posts[0].engagement").value(nullValue()))
                .andExpect(jsonPath("$.posts[0].unavailable").value("no_account"))
                .andExpect(jsonPath("$.posts[0].platformNotConnected").value(true));
    }

    @Test
    @DisplayName("FR-03: only a creator reads the creator report; a deleted brand stays in it under the name kept on the deal")
    void rolesAndADeletedBrand() throws Exception {
        Account gone = approved("BRAND", "Gone Brand");
        Account creator = approved("CREATOR", "Ali Eats");
        finish(gone, creator, activeDeal(gone, creator));
        deleteAccount(gone, PASSWORD).andExpect(status().isNoContent());

        report(creator, PATH).andExpect(status().isOk())
                .andExpect(jsonPath("$.summary.earned").value(250_000))
                .andExpect(jsonPath("$.summary.stillOwed").value(0))
                .andExpect(jsonPath("$.byBrand", hasSize(1)))
                .andExpect(jsonPath("$.byBrand[0].brand.name").value("Gone Brand"))
                .andExpect(jsonPath("$.byBrand[0].brand.deleted").value(true))
                .andExpect(jsonPath("$.posts[0].brand.name").value("Gone Brand"));

        report(null, PATH).andExpect(status().isUnauthorized());
        report(approved("BRAND", "Zain Cafe"), PATH).andExpect(status().isForbidden());
        report(admin("Huda Admin"), PATH).andExpect(status().isForbidden());
    }
}
