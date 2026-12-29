package iq.wasla.stats;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.Map;

import com.jayway.jsonpath.JsonPath;

import iq.wasla.campaigns.TestClock;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

/**
 * FR-06, FR-07, NFR-06: connected accounts on the pages that show a creator, in the three reports,
 * in the export of my data and at account deletion (THE-24 ST-08, RP-11, RP-12).
 */
class StatsViewsIT extends StatsIntegrationTest {

    @Test
    @DisplayName("FR-06: the public page and a brand see a creator's connected accounts with the latest snapshot and its date; only the creator and an admin see a disconnected one")
    void whoSeesWhichAccounts() throws Exception {
        Account brand = approved("BRAND", "Zain Cafe");
        Account creator = approved("CREATOR", "Noor Styles");
        String profile = creatorProfileId(creator);
        String handle = one("select public_handle from creator_profiles where id = ?::uuid", String.class, profile);
        TestClock.setBaghdad("2027-03-01T10:00:00");
        String instagram = connect(creator, "instagram", key("noor"));
        connect(creator, "tiktok", key("noor"));
        asSystem("update social_accounts set status = 'DISCONNECTED' where id = ?::uuid", instagram);
        refreshDerived(creator);

        mvc.perform(get("/api/v1/public/creators/" + handle))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.verified").value(true))
                .andExpect(jsonPath("$.accounts[*].platform", contains("tiktok")))
                .andExpect(jsonPath("$.accounts[0].status").value("connected"))
                .andExpect(jsonPath("$.accounts[0].latest.followers").isNumber())
                .andExpect(jsonPath("$.accounts[0].latest.takenAt").value("2027-03-01T07:00:00Z"))
                .andExpect(jsonPath("$.accounts[0].lastSyncedAt").value("2027-03-01T07:00:00Z"))
                .andExpect(jsonPath("$.accounts[0].history[0].month").value("2027-03"))
                .andExpect(jsonPath("$.accounts[0].stale").value(false));
        profileOf(brand.auth(), profile).andExpect(jsonPath("$.accounts[*].platform", contains("tiktok")))
                .andExpect(jsonPath("$.verified").value(true));
        profileOf(creator.auth(), profile).andExpect(jsonPath("$.accounts[*].status", contains("disconnected", "connected")));
        profileOf(adminAuth(), profile).andExpect(jsonPath("$.accounts[*].status", contains("disconnected", "connected")));
        myProfile(creator).andExpect(jsonPath("$.accounts", hasSize(2)))
                .andExpect(jsonPath("$.completeness.missing").value(not(hasItem("account"))));

        // In review again: the public page and the brand lose the profile, and with it the accounts.
        asSystem("update users set review_status = 'PENDING' where id = ?::uuid", creator.id());
        mvc.perform(get("/api/v1/public/creators/" + handle)).andExpect(status().isNotFound());
        profileOf(brand.auth(), profile).andExpect(status().isNotFound());
        myProfile(creator).andExpect(jsonPath("$.accounts", hasSize(2)));
    }

    @Test
    @DisplayName("FR-07: a verified creator carries the mark on the other side's deal rows")
    void verifiedOnDealRows() throws Exception {
        Account brand = approved("BRAND", "Zain Cafe");
        Account creator = approved("CREATOR", "Noor Styles");
        String dealId = dealBetween(brand, creator);

        deal(brand, dealId).andExpect(jsonPath("$.creator.verified").value(false));
        connect(creator, "instagram", key("noor"));
        deal(brand, dealId).andExpect(jsonPath("$.creator.verified").value(true));
    }

    @Test
    @DisplayName("RP-12: the creator's report has follower growth per connected account: one point per month and the change over the range")
    void creatorReportFollowers() throws Exception {
        Account creator = approved("CREATOR", "Noor Styles");
        TestClock.setBaghdad("2027-01-20T10:00:00");
        String instagram = connect(creator, "instagram", key("noor"));
        TestClock.setBaghdad("2027-01-28T03:30:00");
        job.sync(clock);
        TestClock.setBaghdad("2027-02-15T03:30:00");
        job.sync(clock);
        TestClock.setBaghdad("2027-03-05T03:30:00");
        connect(creator, "tiktok", key("noor"));
        job.sync(clock);
        long january = followersOn(instagram, "2027-01-28");
        long february = followersOn(instagram, "2027-02-15");
        long march = followersOn(instagram, "2027-03-05");

        report(creator.auth(), "me/reports/creator", "period", "custom", "from", "2027-01-01", "to", "2027-03-31")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.followers[*].platform", contains("instagram", "tiktok")))
                .andExpect(jsonPath("$.followers[0].history[*].month", contains("2027-01", "2027-02", "2027-03")))
                .andExpect(jsonPath("$.followers[0].history[0].followers").value(january))
                .andExpect(jsonPath("$.followers[0].history[2].followers").value(march))
                .andExpect(jsonPath("$.followers[0].change").value(march - january))
                .andExpect(jsonPath("$.followers[1].history[*].month", contains("2027-03")))
                .andExpect(jsonPath("$.followers[1].change").value(0));
        report(creator.auth(), "me/reports/creator", "period", "custom", "from", "2027-02-01", "to", "2027-03-31", "platform", "instagram")
                .andExpect(jsonPath("$.followers", hasSize(1)))
                .andExpect(jsonPath("$.followers[0].history[*].month", contains("2027-02", "2027-03")))
                .andExpect(jsonPath("$.followers[0].change").value(march - february));
        report(creator.auth(), "me/reports/creator", "period", "custom", "from", "2026-10-01", "to", "2026-12-31")
                .andExpect(jsonPath("$.followers", hasSize(0)));
        assertThat(march).isGreaterThan(february).isGreaterThan(january);
    }

    @Test
    @DisplayName("RP-11: the campaign report's funnel counts the applicants who have a connected account")
    void campaignFunnel() throws Exception {
        Account brand = approved("BRAND", "Zain Cafe");
        Account connected = approved("CREATOR", "Noor Styles");
        Account lost = approved("CREATOR", "Rami Revoked");
        Account none = approved("CREATOR", "Nadia None");
        String campaign = campaign(brand, new Spec());
        connect(connected, "instagram", key("noor"));
        String gone = connect(lost, "instagram", key("rami"));
        asSystem("update social_accounts set status = 'DISCONNECTED' where id = ?::uuid", gone);
        applied(connected, campaign);
        applied(lost, campaign);
        applied(none, campaign);

        report(brand.auth(), "me/reports/campaigns/" + campaign)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.funnel.applications").value(3))
                .andExpect(jsonPath("$.funnel.withConnectedAccount").value(1));
    }

    @Test
    @DisplayName("RP-11: the admin's report counts verified creators and, per platform, connected and stale accounts and today's sync failures")
    void adminReport() throws Exception {
        String admin = adminAuth();
        long verifiedBefore = number(report(admin, "admin/reports"), "$.summary.verifiedCreators");
        Account fresh = approved("CREATOR", "Noor Styles");
        Account flaky = approved("CREATOR", "Flaky Fatima");
        Account revoked = approved("CREATOR", "Rami Revoked");
        asSystem("update creator_profiles set city_id = 'duhok' where user_id in (?::uuid, ?::uuid)", fresh.id(), flaky.id());
        TestClock.setBaghdad("2027-03-01T10:00:00");
        connect(fresh, "instagram", key("noor"));
        connect(fresh, "tiktok", key("noor"));
        connect(flaky, "instagram", key("flaky"));
        connect(revoked, "instagram", key("revoked"));

        TestClock.setBaghdad("2027-03-10T03:30:00");
        job.sync(clock);

        report(admin, "admin/reports")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.summary.verifiedCreators").value(verifiedBefore + 1))
                .andExpect(jsonPath("$.platformConnections[*].platform", contains("instagram", "tiktok", "youtube")))
                // Instagram: fresh and flaky are connected, flaky is stale and failed today, revoked was refused today.
                .andExpect(jsonPath("$.platformConnections[0].connected").value(2))
                .andExpect(jsonPath("$.platformConnections[0].stale").value(1))
                .andExpect(jsonPath("$.platformConnections[0].syncFailuresToday").value(2))
                .andExpect(jsonPath("$.platformConnections[1].connected").value(1))
                .andExpect(jsonPath("$.platformConnections[1].stale").value(0))
                .andExpect(jsonPath("$.platformConnections[1].syncFailuresToday").value(0))
                .andExpect(jsonPath("$.platformConnections[2].connected").value(0));
        report(admin, "admin/reports", "cityId", "duhok")
                .andExpect(jsonPath("$.summary.verifiedCreators").value(1))
                .andExpect(jsonPath("$.platformConnections[0].connected").value(2))
                .andExpect(jsonPath("$.platformConnections[0].syncFailuresToday").value(1));

        // Tomorrow, today's failures are yesterday's.
        TestClock.setBaghdad("2027-03-11T01:00:00");
        report(admin, "admin/reports").andExpect(jsonPath("$.platformConnections[0].syncFailuresToday").value(0))
                .andExpect(jsonPath("$.platformConnections[0].stale").value(1));
    }

    @Test
    @DisplayName("NFR-06, NFR-04: the export of my data has my accounts and their snapshots, and no token nor the platform's id of the account")
    void exportHasAccountsWithoutTokens() throws Exception {
        Account creator = approved("CREATOR", "Noor Styles");
        Account other = approved("CREATOR", "Ali Eats");
        String key = key("noor");
        TestClock.setBaghdad("2027-03-01T10:00:00");
        connect(creator, "instagram", key);
        connect(other, "instagram", key("ali"));
        TestClock.setBaghdad("2027-03-02T03:30:00");
        job.sync(clock);
        TestClock.reset();

        String file = mvc.perform(get("/api/v1/me/export").header(HttpHeaders.AUTHORIZATION, creator.auth()))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();

        List<Map<String, Object>> accounts = JsonPath.read(file, "$.platformAccounts");
        assertThat(accounts).hasSize(1);
        assertThat(accounts.getFirst()).containsEntry("platform", "instagram").containsEntry("handle", "@" + key)
                .containsEntry("status", "connected").containsKeys("connectedAt", "lastSyncedAt")
                .doesNotContainKeys("platformAccountId", "platform_account_id", "accessToken", "refreshToken", "id");
        List<Map<String, Object>> snapshots = JsonPath.read(file, "$.platformAccounts[0].snapshots");
        assertThat(snapshots).extracting(snapshot -> snapshot.get("day")).containsExactly("2027-03-01", "2027-03-02");
        assertThat(snapshots.getFirst()).containsKeys("followers", "avgViews", "avgLikes", "avgComments", "engagementRate",
                "audienceByCountry", "audienceByAge");
        String sealed = one("select t.access_token from social_account_tokens t join social_accounts a on a.id = t.account_id"
                + " join creator_profiles p on p.id = a.creator_profile_id where p.user_id = ?::uuid", String.class, creator.id());
        assertThat(file).doesNotContain("fake-instagram-").doesNotContain("fake-access").doesNotContain("fake-refresh")
                .doesNotContain(sealed).doesNotContain("@ali");
        String brandsFile = mvc.perform(get("/api/v1/me/export").header(HttpHeaders.AUTHORIZATION, approved("BRAND", "Zain Cafe").auth()))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat((List<?>) JsonPath.read(brandsFile, "$.platformAccounts")).isEmpty();
    }

    @Test
    @DisplayName("NFR-06: deleting the account removes the creator's accounts, tokens and snapshots, and frees the platform account")
    void deletingTheAccountRemovesThem() throws Exception {
        Account creator = approved("CREATOR", "Noor Styles");
        Account next = approved("CREATOR", "Ali Eats");
        String key = key("noor");
        String accountId = connect(creator, "instagram", key);
        String pending = stateOf(reconnect(creator, accountId));
        assertThat(one("select verified from creator_profiles where user_id = ?::uuid", Boolean.class, creator.id())).isTrue();

        mvc.perform(post("/api/v1/me/delete").header(HttpHeaders.AUTHORIZATION, creator.auth())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"password\":\"correct horse battery\"}"))
                .andExpect(status().is2xxSuccessful());

        assertThat(count("select count(*) from social_accounts where id = ?::uuid", accountId)).isZero();
        assertThat(count("select count(*) from social_account_tokens where account_id = ?::uuid", accountId)).isZero();
        assertThat(count("select count(*) from stats_snapshots where account_id = ?::uuid", accountId)).isZero();
        assertThat(count("select count(*) from social_connect_states where state_hash = ?", ConnectService.hash(pending))).isZero();
        assertThat(one("select verified or top_followers is not null from creator_profiles where user_id = ?::uuid",
                Boolean.class, creator.id())).isFalse();
        assertThat(one("select status from users where id = ?::uuid", String.class, creator.id())).isEqualTo("DELETED");
        connect(next, "instagram", key);
    }

    private ResultActions profileOf(String auth, String profileId) throws Exception {
        return mvc.perform(get("/api/v1/creators/" + profileId).header(HttpHeaders.AUTHORIZATION, auth));
    }

    private ResultActions report(String auth, String path, String... query) throws Exception {
        var request = get("/api/v1/" + path).header(HttpHeaders.AUTHORIZATION, auth);
        for (int i = 0; i < query.length; i += 2) {
            request.param(query[i], query[i + 1]);
        }
        return mvc.perform(request);
    }

    private static long number(ResultActions result, String path) throws Exception {
        return ((Number) JsonPath.read(result.andReturn().getResponse().getContentAsString(), path)).longValue();
    }

    private long followersOn(String accountId, String day) {
        return one("select followers from stats_snapshots where account_id = ?::uuid and day = ?::date", Long.class, accountId, day);
    }
}
