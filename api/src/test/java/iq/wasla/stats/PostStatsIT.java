package iq.wasla.stats;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import iq.wasla.campaigns.TestClock;
import iq.wasla.common.rls.RlsContext;
import iq.wasla.stats.PostReads.Attempted;
import iq.wasla.stats.PostReads.Outcome;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;

/** THE-39 RP-08, IF-02, IF-03: when an approved post is read, and what is kept of it, with a fixed clock. */
class PostStatsIT extends StatsIntegrationTest {

    private static final LocalDate D0 = TODAY;

    @Autowired
    TokenCipher cipher;

    @Autowired
    PostReads reads;

    private Account brand;
    private Account creator;

    @Test
    @DisplayName("RP-08, IF-03: a post is read once right after the brand approves it, from the creator's account on its platform")
    void readOnApproval() throws Exception {
        start("Noor Styles");
        connect(creator, "instagram", key("noor"));
        // An account on another platform is of no use to an Instagram post.
        connect(creator, "tiktok", key("noor"));

        String post = approvedPost(REEL_LINK);

        assertThat(deliverableState(post)).isEqualTo("APPROVED");
        List<Map<String, Object>> rows = rows(post);
        assertThat(rows).hasSize(1);
        Map<String, Object> row = rows.getFirst();
        assertThat(row.get("day")).hasToString(D0.toString());
        assertThat(row.get("unavailable")).isNull();
        assertThat((Long) row.get("views")).isPositive();
        assertThat((Long) row.get("likes")).isBetween(1L, (Long) row.get("views"));
        assertThat((Long) row.get("comments")).isNotNull();
        Instant submitted = one("select submitted_at from deliverables where id = ?::uuid", Timestamp.class, post).toInstant();
        assertThat(((Timestamp) row.get("posted_at")).toInstant()).isEqualTo(submitted.minusSeconds(3 * 3600));
        assertThat(((Timestamp) row.get("read_at")).toInstant()).isEqualTo(clock.instant());
    }

    @Test
    @DisplayName("RP-08: a post is read every day with the stats sync until it has been up 30 days, one row per Baghdad day, and never after")
    void dailyUntilTheWindowEnds() throws Exception {
        start("Noor Styles");
        connect(creator, "instagram", key("noor"));
        String post = approvedPost(REEL_LINK);

        for (int day = 1; day <= 33; day++) {
            TestClock.setBaghdad(D0.plusDays(day) + "T03:30:00");
            job.sync(clock);
            if (day == 2) {
                job.sync(clock);
            }
        }

        // Up at 09:00 on day 0: still inside 30 days at 03:30 on day 30, past them on day 31.
        List<Map<String, Object>> rows = rows(post);
        assertThat(rows).hasSize(31);
        assertThat(rows.getLast().get("day")).hasToString(D0.plusDays(30).toString());
        List<Long> views = rows.stream().map(row -> (Long) row.get("views")).toList();
        // It grows through its first 7 days and stands still from the first read after them.
        assertThat(views.subList(0, 9)).isSorted().doesNotHaveDuplicates();
        assertThat(Set.copyOf(views.subList(8, 31))).hasSize(1);
        assertThat(rows).allSatisfy(row -> assertThat(row.get("posted_at")).isEqualTo(rows.getFirst().get("posted_at")));
    }

    @Test
    @DisplayName("RP-08: a post approved more than 30 days after it went up is read once")
    void anOldPostIsReadOnce() throws Exception {
        start("Noor Styles");
        connect(creator, "instagram", key("noor"));
        String post = approvedPost("https://www.instagram.com/reel/days-40/");

        TestClock.setBaghdad(D0.plusDays(1) + "T03:30:00");
        job.sync(clock);
        TestClock.setBaghdad(D0.plusDays(2) + "T03:30:00");
        job.sync(clock);

        assertThat(rows(post)).hasSize(1);
        assertThat(rows(post).getFirst().get("day")).hasToString(D0.toString());
    }

    @Test
    @DisplayName("RP-08: a post never read says why: no account on its platform, and it is read once the creator connects one")
    void noAccountThenConnected() throws Exception {
        start("Ali Eats");
        connect(creator, "tiktok", key("ali"));

        String post = approvedPost(REEL_LINK);

        assertThat(reasons(post)).containsExactly("NO_ACCOUNT");
        TestClock.setBaghdad(D0.plusDays(1) + "T03:30:00");
        job.sync(clock);
        assertThat(reasons(post)).containsExactly("NO_ACCOUNT");
        assertThat(rows(post).getFirst().get("day")).hasToString(D0.plusDays(1).toString());

        connect(creator, "instagram", key("ali"));
        TestClock.setBaghdad(D0.plusDays(2) + "T03:30:00");
        job.sync(clock);

        assertThat(rows(post)).hasSize(1);
        assertThat(reasons(post)).containsExactly((String) null);
        assertThat((Long) rows(post).getFirst().get("views")).isPositive();
    }

    @Test
    @DisplayName("RP-08, FR-29: a token refused while a post is read disconnects the account as the sync does, and the post never read says 'disconnected'")
    void refusedTokenDisconnects() throws Exception {
        start("Rami Revoked");
        String accountId = connect(creator, "instagram", key("revoked"));

        String post = approvedPost(REEL_LINK);

        assertThat(reasons(post)).containsExactly("DISCONNECTED");
        assertThat(one("select status from social_accounts where id = ?::uuid", String.class, accountId)).isEqualTo("DISCONNECTED");
        assertThat(count("select count(*) from social_account_tokens where account_id = ?::uuid", accountId)).isZero();
        assertThat(count("select count(*) from notifications where user_id = ?::uuid and kind = 'platform_disconnected'", creator.id()))
                .isOne();
        assertThat(count("select count(*) from audit_log where entity_type = 'social_account' and entity_id = ?::uuid"
                + " and action = 'disconnected_by_platform'", accountId)).isOne();

        TestClock.setBaghdad(D0.plusDays(1) + "T03:30:00");
        job.sync(clock);
        assertThat(reasons(post)).containsExactly("DISCONNECTED");
        assertThat(count("select count(*) from notifications where user_id = ?::uuid and kind = 'platform_disconnected'", creator.id()))
                .isOne();
    }

    @Test
    @DisplayName("RP-08: a post the platform does not find under the account says 'not found'")
    void notFound() throws Exception {
        start("Noor Styles");
        connect(creator, "instagram", key("noor"));

        String post = approvedPost("https://www.instagram.com/reel/missing-C8abc/");

        assertThat(reasons(post)).containsExactly("NOT_FOUND");
        assertThat(rows(post).getFirst().get("views")).isNull();
    }

    @Test
    @DisplayName("RP-08: numbers already read stay when the creator disconnects the account, nothing more is read, and a reconnected account resumes a post still inside its 30 days")
    void numbersStayAfterDisconnect() throws Exception {
        start("Noor Styles");
        String key = key("noor");
        String accountId = connect(creator, "instagram", key);
        String post = approvedPost(REEL_LINK);
        TestClock.setBaghdad(D0.plusDays(1) + "T03:30:00");
        job.sync(clock);
        Long views = (Long) rows(post).getLast().get("views");

        disconnect(creator, accountId).andExpect(status().isNoContent());
        TestClock.setBaghdad(D0.plusDays(2) + "T03:30:00");
        job.sync(clock);

        assertThat(count("select count(*) from social_accounts where id = ?::uuid", accountId)).isZero();
        assertThat(rows(post)).hasSize(2);
        assertThat(reasons(post)).containsOnlyNulls();
        assertThat(rows(post).getLast().get("views")).isEqualTo(views);

        connect(creator, "instagram", key);
        TestClock.setBaghdad(D0.plusDays(3) + "T03:30:00");
        job.sync(clock);

        assertThat(rows(post)).hasSize(3);
        assertThat(rows(post).getLast().get("day")).hasToString(D0.plusDays(3).toString());
        assertThat((Long) rows(post).getLast().get("views")).isGreaterThan(views);
    }

    @Test
    @DisplayName("RP-08, NFR-06: the numbers stay for the brand when the creator deletes their Wasla account, and the account's own stats go")
    void numbersStayAfterTheCreatorLeaves() throws Exception {
        start("Noor Styles");
        String accountId = connect(creator, "instagram", key("noor"));
        String dealId = activeDeal(brand, creator);
        finish(brand, creator, dealId);
        String post = deliverable(dealId, 1);
        Long views = (Long) rows(post).getFirst().get("views");
        String campaign = one("select campaign_id::text from deals where id = ?::uuid", String.class, dealId);

        mvc.perform(post("/api/v1/me/delete").header(HttpHeaders.AUTHORIZATION, creator.auth())
                .contentType(MediaType.APPLICATION_JSON).content("{\"password\":\"correct horse battery\"}"))
                .andExpect(status().isNoContent());
        TestClock.setBaghdad(D0.plusDays(1) + "T03:30:00");
        job.sync(clock);

        assertThat(count("select count(*) from social_accounts where id = ?::uuid", accountId)).isZero();
        assertThat(count("select count(*) from stats_snapshots where account_id = ?::uuid", accountId)).isZero();
        assertThat(rows(post)).hasSize(1);
        assertThat(rows(post).getFirst().get("views")).isEqualTo(views);
        mvc.perform(get("/api/v1/me/reports/campaigns/" + campaign).header(HttpHeaders.AUTHORIZATION, brand.auth()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.posts[0].views").value(views.intValue()))
                .andExpect(jsonPath("$.posts[0].creator.deleted").value(true))
                .andExpect(jsonPath("$.summary.views").value(views.intValue()))
                .andExpect(jsonPath("$.metricsReadAt").exists());
    }

    @Test
    @DisplayName("IF-02: a read that keeps failing is tried three times and left for tomorrow, the approval and the last numbers untouched")
    void threeAttemptsThenTomorrow() throws Exception {
        start("Noor Styles");
        String accountId = connect(creator, "instagram", key("noor"));
        String post = approvedPost(REEL_LINK);
        String second = approvedPost("https://www.instagram.com/reel/Second1/");
        Long views = (Long) rows(post).getFirst().get("views");
        // From here on the platform answers this account's reads with a passing failure.
        asSystem("update social_account_tokens set access_token = ?, expires_at = now() + interval '10 years' where account_id = ?::uuid",
                cipher.encrypt("fake-access:" + key("flaky") + ":1"), accountId);

        // An approval neither fails nor waits because the platform does.
        String third = approvedPost("https://www.instagram.com/reel/Third1/");
        assertThat(deliverableState(third)).isEqualTo("APPROVED");
        assertThat(rows(third)).isEmpty();

        TestClock.setBaghdad(D0.plusDays(1) + "T03:30:00");
        Attempted attempted = reads.read(UUID.fromString(post), clock);

        assertThat(attempted).isEqualTo(new Attempted(Outcome.FAILED, 3));
        assertThat(rows(post)).hasSize(1);
        assertThat(rows(post).getFirst().get("views")).isEqualTo(views);
        assertThat(one("select status from social_accounts where id = ?::uuid", String.class, accountId)).isEqualTo("CONNECTED");

        // In a run, the account's other posts wait for tomorrow after the first three attempts.
        PostReads.Result run = reads.readDue(clock, Set.of());
        assertThat(run.attempts()).isEqualTo(3);
        assertThat(run.failed()).isGreaterThanOrEqualTo(3);
        assertThat(rows(post)).hasSize(1);
        assertThat(rows(second)).hasSize(1);
        assertThat(rows(third)).isEmpty();

        // The platform is back the next day: all three are read again.
        asSystem("update social_account_tokens set access_token = ? where account_id = ?::uuid",
                cipher.encrypt("fake-access:" + key("noor") + ":1"), accountId);
        TestClock.setBaghdad(D0.plusDays(2) + "T03:30:00");
        job.sync(clock);
        assertThat(rows(post)).hasSize(2);
        assertThat((Long) rows(post).getLast().get("views")).isGreaterThan(views);
        assertThat(rows(second)).hasSize(2);
        assertThat(rows(third)).hasSize(1);
        assertThat(reasons(third)).containsOnlyNulls();
    }

    @Test
    @DisplayName("IF-01: a post on a platform that cannot be connected is not read and gets no reason")
    void noAdapterNoRow() throws Exception {
        start("Noor Styles");
        Spec spec = new Spec();
        spec.platforms = List.of("YOUTUBE");
        spec.types = List.of("VIDEO");
        String dealId = dealBetween(brand, creator, campaign(brand, spec), 250_000);
        lock(brand, creator, dealId);
        String post = deliverable(dealId, 1);
        assertThat(one("select platform from deliverables where id = ?::uuid", String.class, post)).isEqualTo("YOUTUBE");
        submit(creator, post, "https://www.youtube.com/watch?v=abc", null).andExpect(status().isOk());
        approve(brand, post).andExpect(status().isOk());

        TestClock.setBaghdad(D0.plusDays(1) + "T03:30:00");
        job.sync(clock);

        assertThat(rows(post)).isEmpty();
    }

    private void start(String creatorName) throws Exception {
        // Signed in before the clock is set: a session is checked against the real time.
        brand = approved("BRAND", "Zain Cafe");
        creator = approved("CREATOR", creatorName);
        TestClock.setBaghdad(D0 + "T12:00:00");
    }

    /** A new deal of the two, its reel submitted with this link and approved; the read that follows has finished. */
    private String approvedPost(String link) throws Exception {
        String dealId = activeDeal(brand, creator);
        String post = deliverable(dealId, 1);
        submit(creator, post, link, null).andExpect(status().isOk());
        approve(brand, post).andExpect(status().isOk());
        return post;
    }

    private List<Map<String, Object>> rows(String deliverableId) {
        return RlsContext.asSystem(tx, () -> jdbc.queryForList(
                "select day, views, likes, comments, posted_at, read_at, unavailable from post_stats"
                        + " where deliverable_id = ?::uuid order by day", deliverableId));
    }

    private List<String> reasons(String deliverableId) {
        return rows(deliverableId).stream().map(row -> (String) row.get("unavailable")).toList();
    }
}
