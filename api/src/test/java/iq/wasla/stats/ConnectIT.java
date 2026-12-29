package iq.wasla.stats;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.greaterThan;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.notNullValue;
import static org.hamcrest.Matchers.nullValue;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import iq.wasla.campaigns.TestClock;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.ResultActions;

/** FR-28, FR-06, NFR-04: connecting, reconnecting and disconnecting a platform account (THE-24 ST-06). */
class ConnectIT extends StatsIntegrationTest {

    @Autowired
    TokenCipher cipher;

    @Test
    @DisplayName("FR-28: the platforms that can be connected are listed for anyone, signed in or not")
    void platforms() throws Exception {
        mvc.perform(get("/api/v1/platforms"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.platforms[*].platform", containsInAnyOrder("instagram", "tiktok")))
                .andExpect(jsonPath("$.platforms[0].simulated").value(true));
    }

    @Test
    @DisplayName("FR-28, FR-06: a creator signs in at the platform and comes back with a connected account and its first snapshot")
    void wholeFlow() throws Exception {
        Account creator = approved("CREATOR", "Noor Styles");
        String key = key("noor");

        ResultActions started = start(creator, "instagram");
        started.andExpect(jsonPath("$.authorizeUrl", startsWith("http://localhost:3000/dev/platform-sign-in?platform=instagram&state=")));
        String state = stateOf(started);
        accounts(creator).andExpect(status().isOk()).andExpect(jsonPath("$", hasSize(0)));

        callback(creator, "instagram", FakePlatformAdapter.codeFor(key), state)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.platform").value("instagram"))
                .andExpect(jsonPath("$.handle").value("@" + key))
                .andExpect(jsonPath("$.status").value("connected"))
                .andExpect(jsonPath("$.creatorId").value(creatorProfileId(creator)))
                .andExpect(jsonPath("$.lastSyncedAt", notNullValue()))
                .andExpect(jsonPath("$.ageDays").value(0))
                .andExpect(jsonPath("$.stale").value(false))
                .andExpect(jsonPath("$.latest.followers", greaterThan(0)))
                .andExpect(jsonPath("$.latest.engagementRate", greaterThan(0.0)))
                .andExpect(jsonPath("$.latest.audienceByCountry[0].label").value("IQ"))
                .andExpect(jsonPath("$.latest.audienceByAge", hasSize(4)))
                .andExpect(jsonPath("$.history", hasSize(1)))
                .andExpect(jsonPath("$.platformAccountId").doesNotExist())
                .andExpect(jsonPath("$.accessToken").doesNotExist());

        accounts(creator).andExpect(jsonPath("$[*].platform", contains("instagram")));
        myProfile(creator)
                .andExpect(jsonPath("$.verified").value(true))
                .andExpect(jsonPath("$.accounts[0].handle").value("@" + key))
                .andExpect(jsonPath("$.completeness.missing").value(not(hasItem("account"))));
        assertThat(count("select count(*) from stats_snapshots s join social_accounts a on a.id = s.account_id"
                + " join creator_profiles p on p.id = a.creator_profile_id where p.user_id = ?::uuid", creator.id())).isOne();
        assertThat(count("select count(*) from audit_log where entity_type = 'social_account' and action = 'connected'"
                + " and actor_id = ?::uuid", creator.id())).isOne();
    }

    @Test
    @DisplayName("NFR-04: the stored tokens are encrypted, and decrypt to what the platform gave")
    void tokensAreEncrypted() throws Exception {
        Account creator = approved("CREATOR", "Noor Styles");
        String key = key("noor");
        String accountId = connect(creator, "instagram", key);

        String access = one("select access_token from social_account_tokens where account_id = ?::uuid", String.class, accountId);
        String refresh = one("select refresh_token from social_account_tokens where account_id = ?::uuid", String.class, accountId);

        assertThat(access).startsWith("v1.").doesNotContain(key).doesNotContain("fake-access");
        assertThat(refresh).startsWith("v1.").doesNotContain(key);
        assertThat(cipher.decrypt(access)).isEqualTo("fake-access:" + key + ":0");
        assertThat(cipher.decrypt(refresh)).isEqualTo("fake-refresh:" + key);
    }

    @Test
    @DisplayName("FR-28: a forged state, a forged code and a state used once are all refused, and nothing is connected")
    void forgedOrReused() throws Exception {
        Account creator = approved("CREATOR", "Noor Styles");
        String key = key("noor");

        refused(callback(creator, "instagram", FakePlatformAdapter.codeFor(key), "forged-state"), "invalid_state");
        refused(callback(creator, "instagram", "forged-code", stateOf(start(creator, "instagram"))), "invalid_state");
        accounts(creator).andExpect(jsonPath("$", hasSize(0)));

        String state = stateOf(start(creator, "instagram"));
        callback(creator, "instagram", FakePlatformAdapter.codeFor(key), state).andExpect(status().isOk());
        refused(callback(creator, "instagram", FakePlatformAdapter.codeFor(key), state), "invalid_state");
        mvc.perform(post("/api/v1/social/callback/instagram")
                .header(HttpHeaders.AUTHORIZATION, creator.auth())).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("invalid_state"));
        accounts(creator).andExpect(jsonPath("$", hasSize(1)));
        assertThat(count("select count(*) from social_connect_states where state_hash = ?", state)).isZero();
        assertThat(count("select count(*) from social_connect_states where state_hash = ?", ConnectService.hash(state))).isOne();
    }

    @Test
    @DisplayName("FR-28: a state belongs to the creator and the platform it was made for, and expires after 10 minutes")
    void stateIsBound() throws Exception {
        Account creator = approved("CREATOR", "Noor Styles");
        Account other = approved("CREATOR", "Ali Eats");

        String state = stateOf(start(creator, "instagram"));
        refused(callback(other, "instagram", FakePlatformAdapter.codeFor(key("ali")), state), "invalid_state");
        refused(callback(creator, "tiktok", FakePlatformAdapter.codeFor(key("noor")), state), "invalid_state");
        // Neither wrong use spent it: its owner still finishes.
        callback(creator, "instagram", FakePlatformAdapter.codeFor(key("noor")), state).andExpect(status().isOk());

        TestClock.setBaghdad("2027-03-01T10:00:00");
        String late = stateOf(start(creator, "tiktok"));
        TestClock.setBaghdad("2027-03-01T10:09:59");
        String inTime = stateOf(start(other, "tiktok"));
        TestClock.setBaghdad("2027-03-01T10:10:00");
        refused(callback(creator, "tiktok", FakePlatformAdapter.codeFor(key("noor")), late), "invalid_state");
        callback(other, "tiktok", FakePlatformAdapter.codeFor(key("ali")), inTime).andExpect(status().isOk());
    }

    @Test
    @DisplayName("FR-28: one account per platform for a creator; a second on the same platform is refused, another platform is fine")
    void oneAccountPerPlatform() throws Exception {
        Account creator = approved("CREATOR", "Noor Styles");
        String pending = stateOf(start(creator, "instagram"));
        connect(creator, "instagram", key("noor"));

        refused(start(creator, "instagram"), "already_connected");
        // A sign-in started before the first one finished meets the same rule when it comes back.
        refused(callback(creator, "instagram", FakePlatformAdapter.codeFor(key("second")), pending), "already_connected");
        connect(creator, "tiktok", key("noor"));

        accounts(creator).andExpect(jsonPath("$[*].platform", contains("instagram", "tiktok")))
                .andExpect(jsonPath("$[1].latest.audienceByCountry", nullValue()))
                .andExpect(jsonPath("$[1].latest.audienceByAge", nullValue()));
    }

    @Test
    @DisplayName("FR-28: a platform account already connected by another creator is refused")
    void accountTaken() throws Exception {
        Account first = approved("CREATOR", "Noor Styles");
        Account second = approved("CREATOR", "Ali Eats");
        String key = key("shared");
        connect(first, "instagram", key);

        refused(callback(second, "instagram", FakePlatformAdapter.codeFor(key), stateOf(start(second, "instagram"))), "account_taken");

        accounts(second).andExpect(jsonPath("$", hasSize(0)));
        // The same name on another platform is another account.
        connect(second, "tiktok", key);
    }

    @Test
    @DisplayName("FR-28: a platform with no adapter cannot be connected, and only a creator connects")
    void unavailableAndRoles() throws Exception {
        Account creator = approved("CREATOR", "Noor Styles");
        Account brand = approved("BRAND", "Zain Cafe");

        refused(start(creator, "youtube"), "platform_unavailable");
        refused(callback(creator, "youtube", "fake.any", "state"), "platform_unavailable");
        start(creator, "myspace").andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("validation_failed"));
        start(brand, "instagram").andExpect(status().isForbidden());
        accounts(brand).andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/me/social-accounts/instagram/connect"))
                .andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/dev/fake-platforms/instagram/accounts").header(HttpHeaders.AUTHORIZATION, creator.auth()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accounts[*].key", contains("noor.styles", "ali.eats", "revoked.account", "flaky.account")))
                .andExpect(jsonPath("$.accounts[2].behaviour").value("token_refused"))
                .andExpect(jsonPath("$.accounts[3].behaviour").value("temporary_failure"));
        mvc.perform(get("/api/v1/dev/fake-platforms/youtube/accounts").header(HttpHeaders.AUTHORIZATION, creator.auth()))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("FR-28: reconnecting runs the same sign-in and must come back as the same platform account")
    void reconnectFlow() throws Exception {
        Account creator = approved("CREATOR", "Noor Styles");
        Account other = approved("CREATOR", "Ali Eats");
        String key = key("noor");
        String accountId = connect(creator, "instagram", key);
        asSystem("update social_accounts set status = 'DISCONNECTED', last_failure = 'TOKEN_REFUSED', last_failure_at = now()"
                + " where id = ?::uuid", accountId);
        asSystem("delete from social_account_tokens where account_id = ?::uuid", accountId);

        reconnect(other, accountId).andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("social_account_not_found"));
        refused(callback(creator, "instagram", FakePlatformAdapter.codeFor(key("someone-else")), stateOf(reconnect(creator, accountId))),
                "account_mismatch");
        accounts(creator).andExpect(jsonPath("$[0].status").value("disconnected"));

        callback(creator, "instagram", FakePlatformAdapter.codeFor(key), stateOf(reconnect(creator, accountId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(accountId))
                .andExpect(jsonPath("$.status").value("connected"));
        assertThat(count("select count(*) from social_account_tokens where account_id = ?::uuid", accountId)).isOne();
        assertThat(one("select last_failure from social_accounts where id = ?::uuid", String.class, accountId)).isNull();
        myProfile(creator).andExpect(jsonPath("$.verified").value(true));
    }

    @Test
    @DisplayName("FR-28: disconnecting deletes the account, its tokens and its snapshots, and only its owner may")
    void disconnectRemovesEverything() throws Exception {
        Account creator = approved("CREATOR", "Noor Styles");
        Account other = approved("CREATOR", "Ali Eats");
        String key = key("noor");
        String accountId = connect(creator, "instagram", key);
        String pending = stateOf(reconnect(creator, accountId));

        disconnect(other, accountId).andExpect(status().isNotFound());
        disconnect(creator, "not-an-id").andExpect(status().isNotFound());
        assertThat(count("select count(*) from social_accounts where id = ?::uuid", accountId)).isOne();

        disconnect(creator, accountId).andExpect(status().isNoContent());

        assertThat(count("select count(*) from social_accounts where id = ?::uuid", accountId)).isZero();
        assertThat(count("select count(*) from social_account_tokens where account_id = ?::uuid", accountId)).isZero();
        assertThat(count("select count(*) from stats_snapshots where account_id = ?::uuid", accountId)).isZero();
        accounts(creator).andExpect(jsonPath("$", hasSize(0)));
        myProfile(creator).andExpect(jsonPath("$.verified").value(false)).andExpect(jsonPath("$.accounts", hasSize(0)));
        refused(callback(creator, "instagram", FakePlatformAdapter.codeFor(key), pending), "invalid_state");
        // The platform account is free again, for anyone.
        connect(other, "instagram", key);
    }

    private static void refused(ResultActions result, String code) throws Exception {
        result.andExpect(status().isConflict()).andExpect(jsonPath("$.code").value(code));
    }
}
