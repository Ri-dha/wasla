package iq.wasla.stats;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasItems;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.Map;

import iq.wasla.campaigns.TestClock;
import iq.wasla.common.rls.RlsContext;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;

/** FR-29, IF-02, IF-03: the daily sync of connected accounts, with a fixed clock (THE-24 ST-04). */
class SyncJobIT extends StatsIntegrationTest {

    @Autowired
    TokenCipher cipher;

    @Test
    @DisplayName("FR-29: every run writes one snapshot per account per Baghdad day, and a second run on the same day replaces it")
    void oneSnapshotPerDay() throws Exception {
        Account creator = approved("CREATOR", "Noor Styles");
        TestClock.setBaghdad("2027-03-01T10:00:00");
        String instagram = connect(creator, "instagram", key("noor"));
        String tiktok = connect(creator, "tiktok", key("noor"));
        long firstDay = one("select followers from stats_snapshots where account_id = ?::uuid", Long.class, instagram);

        TestClock.setBaghdad("2027-03-01T23:30:00");
        StatsSyncJob.Result sameDay = job.sync(clock);

        assertThat(sameDay).isEqualTo(new StatsSyncJob.Result(2, 2, 0, 0, 2));
        assertThat(days(instagram)).containsExactly("2027-03-01");
        assertThat(days(tiktok)).containsExactly("2027-03-01");

        // 00:30 in Baghdad is still the day before in UTC: the day is Baghdad's.
        TestClock.setBaghdad("2027-03-02T00:30:00");
        job.sync(clock);
        job.sync(clock);
        TestClock.setBaghdad("2027-03-03T03:30:00");
        job.sync(clock);

        assertThat(days(instagram)).containsExactly("2027-03-01", "2027-03-02", "2027-03-03");
        assertThat(days(tiktok)).containsExactly("2027-03-01", "2027-03-02", "2027-03-03");
        Map<String, Object> account = RlsContext.asSystem(tx, () -> jdbc.queryForMap(
                "select followers, (last_synced_at at time zone 'Asia/Baghdad')::text as synced, last_failure from social_accounts"
                        + " where id = ?::uuid", instagram));
        assertThat((Long) account.get("followers")).isGreaterThan(firstDay)
                .isEqualTo(one("select followers from stats_snapshots where account_id = ?::uuid and day = '2027-03-03'", Long.class, instagram));
        assertThat((String) account.get("synced")).startsWith("2027-03-03 03:30");
        assertThat(account.get("last_failure")).isNull();
        accounts(creator).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].history", hasSize(1)))
                .andExpect(jsonPath("$[0].history[0].month").value("2027-03"))
                .andExpect(jsonPath("$[0].history[0].followers").value(account.get("followers")))
                .andExpect(jsonPath("$[0].ageDays").value(0));
    }

    @Test
    @DisplayName("FR-29, NFR-04: an expired token is refreshed before the read, and the new one is stored encrypted")
    void refreshesWhenNeeded() throws Exception {
        Account creator = approved("CREATOR", "Noor Styles");
        String key = key("noor");
        TestClock.setBaghdad("2027-03-01T10:00:00");
        String accountId = connect(creator, "instagram", key);

        TestClock.setBaghdad("2027-03-01T10:30:00");
        job.sync(clock);
        assertThat(accessToken(accountId)).isEqualTo("fake-access:" + key + ":0");

        TestClock.setBaghdad("2027-03-02T03:30:00");
        assertThat(job.sync(clock).synced()).isOne();

        assertThat(accessToken(accountId)).isEqualTo("fake-access:" + key + ":1");
        assertThat(one("select access_token from social_account_tokens where account_id = ?::uuid", String.class, accountId))
                .startsWith("v1.").doesNotContain("fake-access");
        assertThat(one("select (expires_at at time zone 'Asia/Baghdad')::text from social_account_tokens where account_id = ?::uuid",
                String.class, accountId)).startsWith("2027-03-02 04:30");
    }

    @Test
    @DisplayName("IF-02: a read that keeps failing is tried three times, then left for tomorrow with the failure noted")
    void threeAttemptsThenTomorrow() throws Exception {
        Account creator = approved("CREATOR", "Flaky Fatima");
        TestClock.setBaghdad("2027-03-01T10:00:00");
        String accountId = connect(creator, "instagram", key("flaky"));

        TestClock.setBaghdad("2027-03-02T03:30:00");
        StatsSyncJob.Result result = job.sync(clock);

        assertThat(result).isEqualTo(new StatsSyncJob.Result(1, 0, 1, 0, 3));
        assertThat(days(accountId)).containsExactly("2027-03-01");
        Map<String, Object> account = RlsContext.asSystem(tx, () -> jdbc.queryForMap("""
                select status, last_failure, (last_failure_at at time zone 'Asia/Baghdad')::text as failed,
                       (last_synced_at at time zone 'Asia/Baghdad')::text as synced
                from social_accounts where id = ?::uuid
                """, accountId));
        assertThat(account).containsEntry("status", "CONNECTED").containsEntry("last_failure", "TEMPORARY");
        assertThat((String) account.get("failed")).startsWith("2027-03-02 03:30");
        assertThat((String) account.get("synced")).startsWith("2027-03-01 10:00");
        assertThat(count("select count(*) from notifications where user_id = ?::uuid and kind = 'platform_disconnected'", creator.id()))
                .isZero();

        // Tomorrow it is tried again, three times more.
        TestClock.setBaghdad("2027-03-03T03:30:00");
        assertThat(job.sync(clock)).isEqualTo(new StatsSyncJob.Result(1, 0, 1, 0, 3));
        myProfile(creator).andExpect(jsonPath("$.accounts[0].status").value("connected"))
                .andExpect(jsonPath("$.accounts[0].ageDays").value(2))
                .andExpect(jsonPath("$.verified").value(true));
    }

    @Test
    @DisplayName("FR-29: a refused token disconnects the account at once, deletes its tokens and tells the creator")
    void refusedTokenDisconnects() throws Exception {
        Account creator = approved("CREATOR", "Rami Revoked");
        TestClock.setBaghdad("2027-03-01T10:00:00");
        String accountId = connect(creator, "instagram", key("revoked"));
        myProfile(creator).andExpect(jsonPath("$.verified").value(true));

        TestClock.setBaghdad("2027-03-02T03:30:00");
        StatsSyncJob.Result result = job.sync(clock);

        assertThat(result).isEqualTo(new StatsSyncJob.Result(1, 0, 0, 1, 1));
        assertThat(one("select status from social_accounts where id = ?::uuid", String.class, accountId)).isEqualTo("DISCONNECTED");
        assertThat(one("select last_failure from social_accounts where id = ?::uuid", String.class, accountId)).isEqualTo("TOKEN_REFUSED");
        assertThat(count("select count(*) from social_account_tokens where account_id = ?::uuid", accountId)).isZero();
        assertThat(days(accountId)).containsExactly("2027-03-01");
        assertThat(one("select params->>'detail' from notifications where user_id = ?::uuid and kind = 'platform_disconnected'",
                String.class, creator.id())).isEqualTo("instagram");
        assertThat(count("select count(*) from audit_log where entity_type = 'social_account' and entity_id = ?::uuid"
                + " and action = 'disconnected_by_platform' and actor_id is null", accountId)).isOne();
        myProfile(creator)
                .andExpect(jsonPath("$.verified").value(false))
                .andExpect(jsonPath("$.accounts[0].status").value("disconnected"))
                .andExpect(jsonPath("$.completeness.missing", hasItem("account")));
        mvc.perform(get("/api/v1/me/notifications")
                        .header(HttpHeaders.AUTHORIZATION, creator.auth()))
                .andExpect(jsonPath("$.items[0].kind").value("platform_disconnected"))
                .andExpect(jsonPath("$.items[0].topic").value("account"))
                .andExpect(jsonPath("$.items[0].detail").value("instagram"))
                .andExpect(jsonPath("$.items[0].target.type").value("profile"));

        // It is not tried again, and the creator is not told twice.
        TestClock.setBaghdad("2027-03-03T03:30:00");
        assertThat(job.sync(clock)).isEqualTo(new StatsSyncJob.Result(0, 0, 0, 0, 0));
        assertThat(count("select count(*) from notifications where user_id = ?::uuid and kind = 'platform_disconnected'", creator.id()))
                .isOne();
    }

    @Test
    @DisplayName("FR-29: one account's failure does not stop the others, whatever the failure")
    void oneFailureDoesNotStopTheOthers() throws Exception {
        Account flaky = approved("CREATOR", "Flaky Fatima");
        Account revoked = approved("CREATOR", "Rami Revoked");
        Account broken = approved("CREATOR", "Broken Bilal");
        Account fine = approved("CREATOR", "Noor Styles");
        TestClock.setBaghdad("2027-03-01T10:00:00");
        connect(flaky, "instagram", key("flaky"));
        connect(revoked, "instagram", key("revoked"));
        String brokenId = connect(broken, "instagram", key("broken"));
        String fineId = connect(fine, "instagram", key("noor"));
        String fineTiktok = connect(fine, "tiktok", key("noor"));
        // Tokens nobody can decrypt: the account fails in a way no adapter foresaw.
        asSystem("update social_account_tokens set access_token = 'v1.AAAA' where account_id = ?::uuid", brokenId);
        // The failing ones come first.
        asSystem("update social_accounts set last_synced_at = last_synced_at + interval '1 hour' where id in (?::uuid, ?::uuid)",
                fineId, fineTiktok);

        TestClock.setBaghdad("2027-03-02T03:30:00");
        StatsSyncJob.Result result = job.sync(clock);

        assertThat(result).isEqualTo(new StatsSyncJob.Result(5, 2, 2, 1, 6));
        assertThat(days(fineId)).containsExactly("2027-03-01", "2027-03-02");
        assertThat(days(fineTiktok)).containsExactly("2027-03-01", "2027-03-02");
        assertThat(days(brokenId)).containsExactly("2027-03-01");
    }

    @Test
    @DisplayName("FR-29, FR-16: the accounts of a suspended creator are skipped by the sync and shown to nobody")
    void suspendedIsSkipped() throws Exception {
        Account brand = approved("BRAND", "Zain Cafe");
        Account suspended = approved("CREATOR", "Sami Suspended");
        Account active = approved("CREATOR", "Noor Styles");
        TestClock.setBaghdad("2027-03-01T10:00:00");
        String suspendedId = connect(suspended, "instagram", key("sami"));
        String activeId = connect(active, "instagram", key("noor"));
        String suspendedProfile = creatorProfileId(suspended);
        search(brand).andExpect(jsonPath("$.items[*].id", hasItems(suspendedProfile, creatorProfileId(active))));
        asSystem("update users set status = 'SUSPENDED' where id = ?::uuid", suspended.id());

        TestClock.setBaghdad("2027-03-02T03:30:00");
        StatsSyncJob.Result result = job.sync(clock);

        assertThat(result).isEqualTo(new StatsSyncJob.Result(1, 1, 0, 0, 1));
        assertThat(days(suspendedId)).containsExactly("2027-03-01");
        assertThat(days(activeId)).containsExactly("2027-03-01", "2027-03-02");
        search(brand).andExpect(jsonPath("$.items[*].id", not(hasItem(suspendedProfile))));
        mvc.perform(get("/api/v1/creators/" + suspendedProfile)
                .header(HttpHeaders.AUTHORIZATION, brand.auth())).andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("FR-28: the run clears sign-ins that were started and never finished")
    void clearsOldStates() throws Exception {
        Account creator = approved("CREATOR", "Noor Styles");
        TestClock.setBaghdad("2027-03-01T10:00:00");
        String abandoned = stateOf(start(creator, "instagram"));
        TestClock.setBaghdad("2027-03-02T10:00:00");
        String recent = stateOf(start(creator, "tiktok"));

        TestClock.setBaghdad("2027-03-02T10:20:00");
        job.sync(clock);

        assertThat(count("select count(*) from social_connect_states where state_hash = ?", ConnectService.hash(abandoned))).isZero();
        assertThat(count("select count(*) from social_connect_states where state_hash = ?", ConnectService.hash(recent))).isOne();
    }

    private List<String> days(String accountId) {
        return RlsContext.asSystem(tx, () -> jdbc.queryForList(
                "select day::text from stats_snapshots where account_id = ?::uuid order by day", String.class, accountId));
    }

    private String accessToken(String accountId) {
        return cipher.decrypt(one("select access_token from social_account_tokens where account_id = ?::uuid", String.class, accountId));
    }
}
