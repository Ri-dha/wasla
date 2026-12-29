package iq.wasla.reports;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.jayway.jsonpath.JsonPath;

import iq.wasla.common.rls.RlsContext;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * NFR-02: each report answers in under 1 second with 3,000 payments and the numbers of 1,500
 * posts (THE-39). Measured as a
 * running database would answer: statistics gathered, and not the first call.
 */
class ReportTimingIT extends ReportsIntegrationTest {

    private static final Logger log = LoggerFactory.getLogger(ReportTimingIT.class);
    private static final int DEALS = 1_500;
    private static final long PRICE = 300_000;
    private static final long LIMIT_MS = 1_000;
    private static final int RUNS = 3;

    private record Call(Account account, String path, String[] query, String total) {
    }

    @Test
    @DisplayName("NFR-02: with 3,000 payments on 1,500 deals the brand, creator, campaign and admin reports each answer in under 1 second")
    void everyReportUnderOneSecond() throws Exception {
        Account brand = approved("BRAND", "Timing Brand");
        Account creator = approved("CREATOR", "Timing Creator");
        Account admin = admin("Timing Admin");
        seed(brand, creator);
        asOwner("analyze");
        try {
            String campaign = one("select c.id::text from campaigns c where c.title = 'report-timing-1'", String.class);
            String[] twoYears = custom(TODAY.minusMonths(23).withDayOfMonth(1), TODAY);
            Map<String, Call> calls = new LinkedHashMap<>();
            calls.put("brand, last 6 months", new Call(brand, "me/reports/brand", new String[] {}, "$.totals.spend"));
            calls.put("brand, 24 months", new Call(brand, "me/reports/brand", twoYears, "$.summary.spend"));
            calls.put("brand, one platform", new Call(brand, "me/reports/brand", custom(TODAY.minusMonths(23).withDayOfMonth(1), TODAY, "platform", "instagram"), "$.summary.spend"));
            calls.put("creator, last 6 months", new Call(creator, "me/reports/creator", new String[] {}, "$.totals.agreed"));
            calls.put("creator, 24 months", new Call(creator, "me/reports/creator", twoYears, "$.summary.earned"));
            calls.put("campaign", new Call(brand, "me/reports/campaigns/" + campaign, new String[] {}, "$.summary.spend"));
            calls.put("admin, last 6 months", new Call(admin, "admin/reports", new String[] {}, "$.summary.brands"));
            calls.put("admin, 24 months", new Call(admin, "admin/reports", twoYears, "$.summary.paymentsTracked"));
            calls.put("admin, one city", new Call(admin, "admin/reports", custom(TODAY.minusMonths(23).withDayOfMonth(1), TODAY, "cityId", "karbala"), "$.summary.paymentsTracked"));

            for (var call : calls.entrySet()) {
                Call c = call.getValue();
                String body = report(c.account(), c.path(), c.query()).andExpect(status().isOk())
                        .andReturn().getResponse().getContentAsString();
                // The best of three, so that a pause of the machine is not taken for a slow report.
                long elapsedMs = Long.MAX_VALUE;
                for (int run = 0; run < RUNS; run++) {
                    long start = System.nanoTime();
                    report(c.account(), c.path(), c.query()).andExpect(status().isOk());
                    elapsedMs = Math.min(elapsedMs, (System.nanoTime() - start) / 1_000_000);
                }
                long total = ((Number) JsonPath.read(body, c.total())).longValue();
                log.info("NFR-02 report [{}]: {} ms, {} = {}", call.getKey(), elapsedMs, c.total(), total);

                assertThat(total).as(call.getKey()).isPositive();
                assertThat(elapsedMs).as("%s took %d ms", call.getKey(), elapsedMs).isLessThan(LIMIT_MS);
            }
            String both = report(brand, "me/reports/brand", twoYears).andReturn().getResponse().getContentAsString();
            assertThat(((Number) JsonPath.read(both, "$.summary.spend")).longValue()).isEqualTo(DEALS * PRICE);
            assertThat(((Number) JsonPath.read(both, "$.summary.paymentsConfirmed")).longValue()).isEqualTo(DEALS * 2L);
            assertThat(((Number) JsonPath.read(both, "$.summary.views")).longValue()).isEqualTo(DEALS * 12_000L);
            String one = report(brand, "me/reports/campaigns/" + campaign).andReturn().getResponse().getContentAsString();
            assertThat(((Number) JsonPath.read(one, "$.summary.views")).longValue()).isEqualTo(12_000L);
            assertThat(((Number) JsonPath.read(one, "$.summary.brandAvgCostPerThousandViews")).longValue()).isEqualTo(25_000L);
            String mine = report(creator, "me/reports/creator", twoYears).andReturn().getResponse().getContentAsString();
            assertThat(JsonPath.<List<Integer>>read(mine, "$.posts[*].views")).hasSize(DEALS).containsOnly(12_000);
        } finally {
            // The campaigns take their applications, deals, deliverables and payments with them.
            asOwner("delete from campaigns where title like 'report-timing-%'");
        }
    }

    /**
     * One campaign, application and completed deal per number, all between the same brand and
     * creator, spread over the last 12 months and all finished a month ago. The deals start through the same update a signing
     * makes, so the database writes their deliverables and payments itself. One statement per step,
     * as system.
     */
    private void seed(Account brand, Account creator) {
        String brandProfile = brandProfileId(brand);
        String creatorProfile = creatorProfileId(creator);
        RlsContext.asSystem(tx, () -> {
            jdbc.update("update brand_profiles set city_id = 'karbala' where id = ?::uuid", brandProfile);
            jdbc.update("""
                    insert into campaigns (brand_profile_id, title, summary, brief, budget_min, budget_max,
                                           application_deadline, content_due_date, state, published_at, closed_at)
                    select ?::uuid, 'report-timing-' || n, 'Timing', 'Timing', 100000, 500000, current_date, current_date + 10,
                           'CLOSED', now() - make_interval(days => 30 + n % 330), now()
                    from generate_series(1, ?) n
                    """, brandProfile, DEALS);
            String seeded = " from campaigns c where c.brand_profile_id = '" + brandProfile + "'::uuid";
            jdbc.update("insert into campaign_niches (campaign_id, position, niche_id) select c.id, 0, 'food'" + seeded);
            jdbc.update("insert into campaign_platforms (campaign_id, platform) select c.id, 'INSTAGRAM'" + seeded);
            jdbc.update("insert into campaign_deliverable_types (campaign_id, deliverable_type) select c.id, 'REEL'" + seeded);
            jdbc.update("insert into applications (campaign_id, creator_profile_id, state, proposed_price, applied_at, decided_at)"
                    + " select c.id, ?::uuid, 'ACCEPTED', " + PRICE + ", c.published_at, c.published_at" + seeded, creatorProfile);
            jdbc.update("""
                    insert into deals (campaign_id, brand_profile_id, creator_profile_id, application_id, created_at)
                    select a.campaign_id, c.brand_profile_id, a.creator_profile_id, a.id, c.published_at
                    from applications a join campaigns c on c.id = a.campaign_id
                    where c.brand_profile_id = ?::uuid
                    """, brandProfile);
            jdbc.update("""
                    insert into contract_terms (deal_id, version, deliverables, payments, price, revisions, usage_rights, edited_by,
                                                accepted_by_brand_at, accepted_by_creator_at, locked_at)
                    select d.id, 1,
                           jsonb_build_array(jsonb_build_object('title', 'Reel', 'type', 'reel', 'platform', 'instagram',
                                                                'dueDate', (d.created_at::date + 10)::text)),
                           jsonb_build_array(
                               jsonb_build_object('trigger', 'on_start', 'amount', ?, 'dueDate', (d.created_at::date + 7)::text),
                               jsonb_build_object('trigger', 'after_approval', 'amount', ?, 'dueDate', (d.created_at::date + 17)::text)),
                           ?, 1, 'CREATOR_ONLY', 'SYSTEM', d.created_at, d.created_at, d.created_at
                    from deals d where d.brand_profile_id = ?::uuid
                    """, PRICE / 2, PRICE / 2, PRICE, brandProfile);
            jdbc.update("update deals set state = 'ACTIVE', locked_version = 1, started_at = created_at where brand_profile_id = ?::uuid",
                    brandProfile);
            String ofBrand = " from deals d where d.id = x.deal_id and d.brand_profile_id = '" + brandProfile + "'::uuid";
            jdbc.update("update deliverables x set state = 'APPROVED', post_url = 'https://www.instagram.com/reel/C8abc/',"
                    + " submitted_at = d.started_at + interval '8 days', approved_at = d.started_at + interval '9 days'" + ofBrand);
            jdbc.update("update payments x set state = 'CONFIRMED', marked_paid_at = d.started_at + (x.sequence * interval '9 days'),"
                    + " confirmed_at = d.started_at + (x.sequence * interval '10 days')" + ofBrand);
            jdbc.update("update deals set state = 'COMPLETED', completed_at = started_at + interval '20 days' where brand_profile_id = ?::uuid",
                    brandProfile);
            // Every post was read on three days.
            jdbc.update("""
                    insert into post_stats (deliverable_id, day, views, likes, comments, posted_at, read_at)
                    select x.id, (x.submitted_at + make_interval(days => n))::date, 4000 * n, 300 * n, 30 * n, x.submitted_at,
                           x.submitted_at + make_interval(days => n)
                    from deliverables x join deals d on d.id = x.deal_id cross join generate_series(1, 3) n
                    where d.brand_profile_id = ?::uuid
                    """, brandProfile);
            return null;
        });
    }
}
