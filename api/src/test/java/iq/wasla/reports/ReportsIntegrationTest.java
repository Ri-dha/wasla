package iq.wasla.reports;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;

import iq.wasla.AccountIntegrationTest;
import iq.wasla.campaigns.TestClock;

import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.ResultActions;

/**
 * Deals taken through real moves on chosen days (THE-39). Two whole months in the past, so every
 * date the terms carry is still ahead of the clock when they are signed.
 */
abstract class ReportsIntegrationTest extends AccountIntegrationTest {

    protected static final YearMonth M0 = YearMonth.from(TODAY).minusMonths(3);
    protected static final YearMonth M1 = M0.plusMonths(1);

    protected static final String TIKTOK_LINK = "https://www.tiktok.com/@sara/video/1";

    protected Account brand;
    protected Account otherBrand;
    protected Account ali;
    protected Account sara;
    protected String campaignA;
    protected String campaignB;
    protected String campaignC;

    /**
     * Zain Cafe's two campaigns and Other Brand's one, over M0 and M1:
     * deal 1 (Ali, First, 300,000) completed, its last payment confirmed at 23:30 UTC on M0's last day;
     * deal 2 (Sara, Second, 200,001) completed, delivered late and both payments marked late;
     * deal 3 (Sara, First) cancelled before signing;
     * deal 4 (Ali, Second, 400,000) half paid, then disputed and settled as cancelled;
     * deal 5 (Sara, Theirs, 500,000) signed and unpaid; deal 6 (Ali, Theirs, 100,000) half paid.
     */
    protected void twoMonthsOfDeals() throws Exception {
        brand = approved("BRAND", "Zain Cafe");
        otherBrand = approved("BRAND", "Other Brand");
        ali = approved("CREATOR", "Ali Eats");
        sara = approved("CREATOR", "Sara Travels");
        Account admin = admin("Huda Admin");
        campaignA = campaign(brand, "First", M0.atDay(2), TODAY.plusDays(10), "INSTAGRAM", "REEL");
        campaignB = campaign(brand, "Second", M1.atDay(1), M1.atDay(4), "TIKTOK", "VIDEO");
        campaignC = campaign(otherBrand, "Theirs", M1.atDay(1), TODAY.plusDays(10), "INSTAGRAM", "REEL");

        on(M0.atDay(5));
        String deal1 = dealBetween(brand, ali, campaignA, 300_000);
        lock(brand, ali, deal1);
        pay(brand, ali, payment(deal1, 1), M0.atDay(10), M0.atDay(10));
        on(M0.atDay(20));
        submit(ali, deliverable(deal1, 1)).andExpect(status().isOk());
        requestChanges(brand, deliverable(deal1, 1), "Show the box first").andExpect(status().isOk());
        on(M0.atDay(21));
        submit(ali, deliverable(deal1, 1)).andExpect(status().isOk());
        on(M0.atDay(22));
        approve(brand, deliverable(deal1, 1)).andExpect(status().isOk());
        // 02:30 on the 1st in Baghdad is 23:30 UTC on the last day of the month before.
        TestClock.setBaghdad(M1.atDay(1) + "T02:30:00");
        markPaid(brand, payment(deal1, 2)).andExpect(status().isOk());
        confirm(ali, payment(deal1, 2)).andExpect(status().isOk());

        on(M1.atDay(2));
        lock(otherBrand, sara, dealBetween(otherBrand, sara, campaignC, 500_000));
        String deal6 = dealBetween(otherBrand, ali, campaignC, 100_000);
        lock(otherBrand, ali, deal6);
        on(M1.atDay(3));
        pay(otherBrand, ali, payment(deal6, 1), M1.atDay(3), M1.atDay(3));
        String deal2 = dealBetween(brand, sara, campaignB, 200_001);
        lock(brand, sara, deal2);
        cancel(sara, dealBetween(brand, sara, campaignA, 250_000)).andExpect(status().isOk());

        on(M1.atDay(4));
        String deal4 = dealBetween(brand, ali, campaignB, 400_000);
        on(M1.atDay(5));
        lock(brand, ali, deal4);
        pay(brand, ali, payment(deal4, 1), M1.atDay(6), M1.atDay(6));
        on(M1.atDay(8));
        raiseDispute(brand, deal4, REASON).andExpect(status().isOk());
        on(M1.atDay(9));
        settle(admin, deal4, "cancel", "The video was never made.").andExpect(status().isOk());

        pay(brand, sara, payment(deal2, 1), M1.atDay(15), M1.atDay(16));
        on(M1.atDay(18));
        submit(sara, deliverable(deal2, 1), TIKTOK_LINK, null).andExpect(status().isOk());
        on(M1.atDay(19));
        approve(brand, deliverable(deal2, 1)).andExpect(status().isOk());
        pay(brand, sara, payment(deal2, 2), M1.atDay(25), M1.atDay(26));
        on(M1.atDay(28));
    }

    /**
     * A read of the post on {@code day}, as the reading job stores it: read at 03:30 in Baghdad, the
     * post up since 10:00 on {@code postedOn}. Replaces the reason a post never read had.
     */
    protected void numbers(String deliverableId, LocalDate postedOn, LocalDate day, long views, long likes, long comments) {
        asSystem("delete from post_stats where deliverable_id = ?::uuid and unavailable is not null", deliverableId);
        asSystem("""
                insert into post_stats (deliverable_id, day, views, likes, comments, posted_at, read_at)
                values (?::uuid, ?::date, ?, ?, ?, (?::date + time '10:00') at time zone 'Asia/Baghdad',
                        (?::date + time '03:30') at time zone 'Asia/Baghdad')
                """, deliverableId, day.toString(), views, likes, comments, postedOn.toString(), day.toString());
    }

    /** Sets the API's clock to noon in Baghdad on that day. */
    protected static void on(LocalDate day) {
        TestClock.setBaghdad(day + "T12:00:00");
    }

    protected static String[] custom(LocalDate from, LocalDate to, String... more) {
        String[] query = new String[6 + more.length];
        System.arraycopy(new String[] {"period", "custom", "from", from.toString(), "to", to.toString()}, 0, query, 0, 6);
        System.arraycopy(more, 0, query, 6, more.length);
        return query;
    }

    /** M0 and M1 whole. */
    protected static String[] bothMonths(String... more) {
        return custom(M0.atDay(1), M1.atEndOfMonth(), more);
    }

    /** {@code path} under /api/v1; {@code query} is name, value, name, value. */
    protected ResultActions report(Account account, String path, String... query) throws Exception {
        var request = get("/api/v1/" + path);
        if (account != null) {
            request.header(HttpHeaders.AUTHORIZATION, account.auth());
        }
        for (int i = 0; i < query.length; i += 2) {
            request.param(query[i], query[i + 1]);
        }
        return mvc.perform(request);
    }

    /** An open campaign, published at noon on {@code published}; its content is due 10 days after {@code deadline}. */
    protected String campaign(Account brand, String title, LocalDate published, LocalDate deadline, String platform,
            String type, String... niches) {
        Spec spec = new Spec();
        spec.title = title;
        spec.publishedAt = published.atTime(12, 0).atZone(iq.wasla.campaigns.CampaignRules.BAGHDAD).toInstant();
        spec.deadline = deadline;
        spec.platforms = List.of(platform);
        spec.types = List.of(type);
        if (niches.length > 0) {
            spec.niches = List.of(niches);
        }
        return campaign(brand, spec);
    }

    /** The brand marks the payment paid on one day and the creator confirms it on another. */
    protected void pay(Account brand, Account creator, String paymentId, LocalDate marked, LocalDate confirmed) throws Exception {
        on(marked);
        markPaid(brand, paymentId).andExpect(status().isOk());
        on(confirmed);
        confirm(creator, paymentId).andExpect(status().isOk());
    }
}
