package iq.wasla.reports;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.sql.Timestamp;
import java.time.LocalDate;

import com.jayway.jsonpath.JsonPath;

import iq.wasla.campaigns.CampaignRules;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * THE-39 RP-06: the admin's report. The database is shared with other tests, so the exact numbers
 * are read through the city filter, on cities no other test uses, and the unfiltered report by
 * what these accounts added to it.
 */
class AdminReportIT extends ReportsIntegrationTest {

    private static final String PATH = "admin/reports";

    private Account admin;

    private static Timestamp at(LocalDate day, int hour) {
        return Timestamp.from(day.atTime(hour, 0).atZone(CampaignRules.BAGHDAD).toInstant());
    }

    private void signedUp(Account account, LocalDate day) {
        asSystem("update users set created_at = ? where id = ?::uuid", at(day, 9), account.id());
    }

    private void reviewed(Account account, String decision, LocalDate day, int uploadedAt, int decidedAt) {
        asSystem("update account_documents set created_at = ?, decision = ?, decided_at = ? where user_id = ?::uuid",
                at(day, uploadedAt), decision, at(day, decidedAt), account.id());
    }

    /** A brand with two campaigns and an idle brand in one city, a creator in another and one with no city, over M0 and M1. */
    private void pilot(String brandCity, String creatorCity) throws Exception {
        Account cafe = approved("BRAND", "Najaf Cafe");
        Account idle = approved("BRAND", "Idle Brand");
        Account ali = approved("CREATOR", "Ali Eats");
        Account sara = approved("CREATOR", "Sara Travels");
        asSystem("update brand_profiles set city_id = ? where user_id in (?::uuid, ?::uuid)", brandCity, cafe.id(), idle.id());
        asSystem("update creator_profiles set city_id = ? where user_id = ?::uuid", creatorCity, ali.id());
        signedUp(cafe, M0.atDay(3));
        signedUp(sara, M0.atDay(6));
        signedUp(idle, M1.atDay(4));
        signedUp(ali, M1.atDay(5));
        reviewed(cafe, "APPROVED", M0.atDay(3), 10, 14);
        reviewed(ali, "REJECTED", M1.atDay(5), 10, 20);
        reviewed(sara, "APPROVED", M0.atDay(6), 10, 11);

        String food = campaign(cafe, "Food week", M0.atDay(2), TODAY.plusDays(10), "INSTAGRAM", "REEL", "food");
        String beauty = campaign(cafe, "Glow box", M1.atDay(2), TODAY.plusDays(10), "INSTAGRAM", "REEL", "beauty", "food");
        Spec spec = new Spec();
        spec.state = "DRAFT";
        campaign(cafe, spec);

        on(M0.atDay(5));
        String deal1 = dealBetween(cafe, ali, food, 300_000);
        opened(deal1, M0.atDay(5));
        on(M0.atDay(6));
        lock(cafe, ali, deal1);
        on(M0.atDay(7));
        applied(sara, food);
        // Due on the 12th: marked paid eight days late.
        pay(cafe, ali, payment(deal1, 1), M0.atDay(20), M0.atDay(21));
        on(M0.atDay(22));
        submit(ali, deliverable(deal1, 1)).andExpect(status().isOk());
        approve(cafe, deliverable(deal1, 1)).andExpect(status().isOk());
        pay(cafe, ali, payment(deal1, 2), M1.atDay(2), M1.atDay(2));

        on(M1.atDay(3));
        opened(dealBetween(cafe, ali, beauty, 249_400), M1.atDay(3));
        String deal3 = dealBetween(cafe, sara, beauty, 200_000);
        opened(deal3, M1.atDay(3));
        on(M1.atDay(4));
        lock(cafe, sara, deal3);
        on(M1.atDay(6));
        raiseDispute(sara, deal3, REASON).andExpect(status().isOk());
        on(M1.atDay(28));
    }

    private void opened(String dealId, LocalDate day) {
        asSystem("update deals set created_at = ? where id = ?::uuid", at(day, 12), dealId);
    }

    private String read(String... query) throws Exception {
        return report(admin, PATH, query).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
    }

    private static long delta(String before, String after, String path) {
        return ((Number) JsonPath.read(after, path)).longValue() - ((Number) JsonPath.read(before, path)).longValue();
    }

    @Test
    @DisplayName("FR-03, FR-25: with a brand's city, every number, the funnel, the review median and the niche rows follow that brand's accounts, campaigns and deals")
    void everyNumberForABrandsCity() throws Exception {
        admin = admin("Huda Admin");
        pilot("najaf", "duhok");

        report(admin, PATH, bothMonths("cityId", "najaf")).andExpect(status().isOk())
                .andExpect(jsonPath("$.range.period").value("custom"))
                .andExpect(jsonPath("$.summary.signedContracts").value(2))
                .andExpect(jsonPath("$.summary.pilotGate").value(20))
                .andExpect(jsonPath("$.summary.brands").value(2))
                .andExpect(jsonPath("$.summary.activeBrands").value(1))
                .andExpect(jsonPath("$.summary.creators").value(0))
                .andExpect(jsonPath("$.summary.paymentsTracked").value(300_000))
                .andExpect(jsonPath("$.summary.paidLatePercent").value(50))
                .andExpect(jsonPath("$.newAccountsByMonth", hasSize(2)))
                .andExpect(jsonPath("$.newAccountsByMonth[0].month").value(M0.toString()))
                .andExpect(jsonPath("$.newAccountsByMonth[0].count").value(1))
                .andExpect(jsonPath("$.newAccountsByMonth[1].count").value(1))
                .andExpect(jsonPath("$.funnel.campaignsPublished").value(2))
                .andExpect(jsonPath("$.funnel.applications").value(4))
                .andExpect(jsonPath("$.funnel.dealsStarted").value(3))
                .andExpect(jsonPath("$.funnel.termsSigned").value(2))
                .andExpect(jsonPath("$.funnel.dealsCompleted").value(1))
                .andExpect(jsonPath("$.reviews", hasSize(2)))
                .andExpect(jsonPath("$.reviews[0].kind").value("TRADE_LICENCE"))
                .andExpect(jsonPath("$.reviews[0].waiting").value(1))
                .andExpect(jsonPath("$.reviews[0].approved").value(1))
                .andExpect(jsonPath("$.reviews[0].rejected").value(0))
                .andExpect(jsonPath("$.reviews[1].kind").value("NATIONAL_ID"))
                .andExpect(jsonPath("$.reviews[1].approved").value(0))
                .andExpect(jsonPath("$.medianReviewHours").value(4))
                .andExpect(jsonPath("$.byNiche", hasSize(2)))
                .andExpect(jsonPath("$.byNiche[0].nicheId").value("beauty"))
                .andExpect(jsonPath("$.byNiche[0].campaigns").value(1))
                .andExpect(jsonPath("$.byNiche[0].applications").value(2))
                .andExpect(jsonPath("$.byNiche[0].deals").value(2))
                .andExpect(jsonPath("$.byNiche[0].averageDeal").value(225_000))
                .andExpect(jsonPath("$.byNiche[0].disputes").value(1))
                .andExpect(jsonPath("$.byNiche[1].nicheId").value("food"))
                .andExpect(jsonPath("$.byNiche[1].campaigns").value(1))
                .andExpect(jsonPath("$.byNiche[1].applications").value(2))
                .andExpect(jsonPath("$.byNiche[1].deals").value(1))
                .andExpect(jsonPath("$.byNiche[1].averageDeal").value(300_000))
                .andExpect(jsonPath("$.byNiche[1].disputes").value(0));

        // The first month alone: one late payment, one review, and what was waiting is still waiting today.
        report(admin, PATH, custom(M0.atDay(1), M0.atEndOfMonth(), "cityId", "najaf")).andExpect(status().isOk())
                .andExpect(jsonPath("$.summary.signedContracts").value(1))
                .andExpect(jsonPath("$.summary.activeBrands").value(1))
                .andExpect(jsonPath("$.summary.paymentsTracked").value(150_000))
                .andExpect(jsonPath("$.summary.paidLatePercent").value(100))
                .andExpect(jsonPath("$.funnel.campaignsPublished").value(1))
                .andExpect(jsonPath("$.funnel.applications").value(2))
                .andExpect(jsonPath("$.funnel.dealsStarted").value(1))
                .andExpect(jsonPath("$.funnel.dealsCompleted").value(0))
                .andExpect(jsonPath("$.reviews[0].waiting").value(1))
                .andExpect(jsonPath("$.reviews[0].approved").value(1))
                .andExpect(jsonPath("$.byNiche", hasSize(1)))
                .andExpect(jsonPath("$.byNiche[0].nicheId").value("food"));
        report(admin, PATH, custom(M0.minusMonths(2).atDay(1), M0.minusMonths(1).atEndOfMonth(), "cityId", "najaf"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.summary.signedContracts").value(0))
                .andExpect(jsonPath("$.summary.brands").value(2))
                .andExpect(jsonPath("$.summary.activeBrands").value(0))
                .andExpect(jsonPath("$.summary.paidLatePercent").value(0))
                .andExpect(jsonPath("$.medianReviewHours").value(nullValue()))
                .andExpect(jsonPath("$.byNiche", hasSize(0)));
    }

    @Test
    @DisplayName("FR-03: with a creator's city, a deal counts when its creator is there, and campaigns and applications of brands elsewhere do not")
    void cityOfACreator() throws Exception {
        admin = admin("Huda Admin");
        pilot("basra", "kirkuk");

        report(admin, PATH, bothMonths("cityId", "kirkuk")).andExpect(status().isOk())
                .andExpect(jsonPath("$.summary.signedContracts").value(1))
                .andExpect(jsonPath("$.summary.brands").value(0))
                .andExpect(jsonPath("$.summary.activeBrands").value(0))
                .andExpect(jsonPath("$.summary.creators").value(1))
                .andExpect(jsonPath("$.summary.paymentsTracked").value(300_000))
                .andExpect(jsonPath("$.newAccountsByMonth[0].count").value(0))
                .andExpect(jsonPath("$.newAccountsByMonth[1].count").value(1))
                .andExpect(jsonPath("$.funnel.campaignsPublished").value(0))
                .andExpect(jsonPath("$.funnel.applications").value(0))
                .andExpect(jsonPath("$.funnel.dealsStarted").value(2))
                .andExpect(jsonPath("$.funnel.termsSigned").value(1))
                .andExpect(jsonPath("$.funnel.dealsCompleted").value(1))
                .andExpect(jsonPath("$.reviews[0].approved").value(0))
                .andExpect(jsonPath("$.reviews[1].rejected").value(1))
                .andExpect(jsonPath("$.medianReviewHours").value(10))
                .andExpect(jsonPath("$.byNiche", hasSize(2)))
                .andExpect(jsonPath("$.byNiche[0].nicheId").value("beauty"))
                .andExpect(jsonPath("$.byNiche[0].campaigns").value(0))
                .andExpect(jsonPath("$.byNiche[0].deals").value(1))
                .andExpect(jsonPath("$.byNiche[0].averageDeal").value(249_000))
                .andExpect(jsonPath("$.byNiche[0].disputes").value(0))
                .andExpect(jsonPath("$.byNiche[1].deals").value(1));
        refused(report(admin, PATH, "cityId", "atlantis"), 400, "validation_failed");
        refused(report(admin, PATH, "period", "custom", "from", "soon", "to", "later"), 400, "validation_failed");
    }

    @Test
    @DisplayName("FR-03: without a city the report covers the whole platform, and only an admin reads it")
    void wholePlatformAndRoles() throws Exception {
        admin = admin("Huda Admin");
        Account brand = approved("BRAND", "Zain Cafe");
        Account creator = approved("CREATOR", "Noor Style");
        String before = read(bothMonths());
        pilot("mosul", "sulaymaniyah");
        String after = read(bothMonths());

        assertThat(delta(before, after, "$.summary.signedContracts")).isEqualTo(2);
        assertThat(delta(before, after, "$.summary.brands")).isEqualTo(2);
        assertThat(delta(before, after, "$.summary.activeBrands")).isEqualTo(1);
        assertThat(delta(before, after, "$.summary.creators")).isEqualTo(2);
        assertThat(delta(before, after, "$.summary.paymentsTracked")).isEqualTo(300_000);
        assertThat(delta(before, after, "$.newAccountsByMonth[0].count")).isEqualTo(2);
        assertThat(delta(before, after, "$.newAccountsByMonth[1].count")).isEqualTo(2);
        assertThat(delta(before, after, "$.funnel.campaignsPublished")).isEqualTo(2);
        assertThat(delta(before, after, "$.funnel.applications")).isEqualTo(4);
        assertThat(delta(before, after, "$.funnel.dealsStarted")).isEqualTo(3);
        assertThat(delta(before, after, "$.funnel.termsSigned")).isEqualTo(2);
        assertThat(delta(before, after, "$.funnel.dealsCompleted")).isEqualTo(1);
        assertThat(delta(before, after, "$.reviews[0].approved")).isEqualTo(1);
        assertThat(delta(before, after, "$.reviews[1].approved")).isEqualTo(1);
        assertThat(delta(before, after, "$.reviews[1].rejected")).isEqualTo(1);
        assertThat((Integer) JsonPath.read(after, "$.summary.pilotGate")).isEqualTo(20);

        report(admin, PATH).andExpect(status().isOk())
                .andExpect(jsonPath("$.range.period").value("last_6_months"))
                .andExpect(jsonPath("$.newAccountsByMonth", hasSize(6)));

        report(null, PATH).andExpect(status().isUnauthorized());
        report(brand, PATH).andExpect(status().isForbidden());
        report(creator, PATH).andExpect(status().isForbidden());
    }
}
