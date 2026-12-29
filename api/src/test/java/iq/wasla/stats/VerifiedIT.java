package iq.wasla.stats;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import iq.wasla.campaigns.TestClock;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.ResultActions;

/** FR-07, FR-06: the Verified rule and the 7-day stale warning (THE-24 ST-05). */
class VerifiedIT extends StatsIntegrationTest {

    @Test
    @DisplayName("FR-07: an account last synced 7 days ago still verifies its creator; on day 8 it is stale and the creator is unverified")
    void daySevenAndDayEight() throws Exception {
        Account brand = approved("BRAND", "Zain Cafe");
        String name = "Fatima " + key("day");
        Account creator = approved("CREATOR", name);
        String profile = creatorProfileId(creator);
        // Its syncs fail from now on, so the last good one stays on 1 March.
        TestClock.setBaghdad("2027-03-01T23:50:00");
        connect(creator, "instagram", key("flaky"));
        assertThat(verifiedMark(creator)).isTrue();

        TestClock.setBaghdad("2027-03-08T23:59:00");
        job.sync(clock);

        assertThat(verifiedMark(creator)).isTrue();
        myProfile(creator).andExpect(jsonPath("$.verified").value(true))
                .andExpect(jsonPath("$.accounts[0].ageDays").value(7))
                .andExpect(jsonPath("$.accounts[0].stale").value(false));
        search(brand, "text", name).andExpect(jsonPath("$.items[0].verified").value(true))
                .andExpect(jsonPath("$.items[0].primary.stale").value(false));
        dashboard(creator).andExpect(jsonPath("$.staleAccounts", hasSize(0)));

        TestClock.setBaghdad("2027-03-09T00:05:00");
        job.sync(clock);

        assertThat(verifiedMark(creator)).isFalse();
        myProfile(creator).andExpect(jsonPath("$.verified").value(false))
                .andExpect(jsonPath("$.accounts[0].status").value("connected"))
                .andExpect(jsonPath("$.accounts[0].ageDays").value(8))
                .andExpect(jsonPath("$.accounts[0].stale").value(true));
        search(brand, "text", name).andExpect(jsonPath("$.items[0].id").value(profile))
                .andExpect(jsonPath("$.items[0].verified").value(false))
                .andExpect(jsonPath("$.items[0].primary.stale").value(true))
                .andExpect(jsonPath("$.items[0].primary.ageDays").value(8));
        dashboard(creator).andExpect(jsonPath("$.staleAccounts", hasSize(1)))
                .andExpect(jsonPath("$.staleAccounts[0].platform").value("instagram"))
                .andExpect(jsonPath("$.profile.verified").value(false));
    }

    @Test
    @DisplayName("FR-07: no account, a disconnected account and a stale account all leave a creator unverified; one fresh account is enough")
    void whoIsVerified() throws Exception {
        Account none = approved("CREATOR", "Nadia None");
        Account disconnected = approved("CREATOR", "Rami Revoked");
        Account stale = approved("CREATOR", "Flaky Fatima");
        Account mixed = approved("CREATOR", "Mona Mixed");
        TestClock.setBaghdad("2027-03-01T10:00:00");
        connect(disconnected, "instagram", key("revoked"));
        connect(stale, "instagram", key("flaky"));
        connect(mixed, "instagram", key("flaky"));
        connect(mixed, "tiktok", key("mona"));

        TestClock.setBaghdad("2027-03-10T03:30:00");
        job.sync(clock);

        assertThat(verifiedMark(none)).isFalse();
        assertThat(verifiedMark(disconnected)).isFalse();
        assertThat(verifiedMark(stale)).isFalse();
        assertThat(verifiedMark(mixed)).isTrue();
        myProfile(none).andExpect(jsonPath("$.verified").value(false)).andExpect(jsonPath("$.accounts", hasSize(0)))
                .andExpect(jsonPath("$.completeness.missing", hasItem("account")));
        myProfile(mixed).andExpect(jsonPath("$.verified").value(true))
                .andExpect(jsonPath("$.accounts[0].stale").value(true))
                .andExpect(jsonPath("$.accounts[1].stale").value(false));
        dashboard(mixed).andExpect(jsonPath("$.staleAccounts", hasSize(1)));
        // A disconnected account is not "stale": it has its own warning.
        dashboard(disconnected).andExpect(jsonPath("$.staleAccounts", hasSize(0)));
    }

    @Test
    @DisplayName("FR-07: the verified mark follows connect, sync and disconnect at once, without waiting for the daily run")
    void followsEveryChange() throws Exception {
        Account creator = approved("CREATOR", "Noor Styles");
        TestClock.setBaghdad("2027-03-01T10:00:00");
        assertThat(verifiedMark(creator)).isFalse();

        String accountId = connect(creator, "instagram", key("noor"));
        assertThat(verifiedMark(creator)).isTrue();
        assertThat(one("select top_followers from creator_profiles where user_id = ?::uuid", Long.class, creator.id()))
                .isEqualTo(one("select followers from social_accounts where id = ?::uuid", Long.class, accountId));

        // An account that aged out while the job was off comes back with its next good sync.
        asSystem("update social_accounts set last_synced_at = last_synced_at - interval '30 days' where id = ?::uuid", accountId);
        TestClock.setBaghdad("2027-03-02T03:30:00");
        asSystem("update creator_profiles set verified = false where user_id = ?::uuid", creator.id());
        job.sync(clock);
        assertThat(verifiedMark(creator)).isTrue();

        disconnect(creator, accountId).andExpect(status().isNoContent());
        assertThat(verifiedMark(creator)).isFalse();
        assertThat(one("select top_followers from creator_profiles where user_id = ?::uuid", Long.class, creator.id())).isNull();
    }

    private boolean verifiedMark(Account creator) {
        return one("select verified from creator_profiles where user_id = ?::uuid", Boolean.class, creator.id());
    }

    private ResultActions dashboard(Account creator) throws Exception {
        return mvc.perform(get("/api/v1/me/dashboard/creator").header(HttpHeaders.AUTHORIZATION, creator.auth()))
                .andExpect(status().isOk());
    }
}
