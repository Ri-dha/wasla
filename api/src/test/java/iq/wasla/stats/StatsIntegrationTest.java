package iq.wasla.stats;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Clock;
import java.util.UUID;

import com.jayway.jsonpath.JsonPath;

import iq.wasla.common.rls.RlsContext;
import iq.wasla.deals.DealsIntegrationTest;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

/**
 * Real creators who connect accounts of the fake platform through the API. The test profile
 * serves Instagram and TikTok with the fake adapter and leaves YouTube without one.
 */
public abstract class StatsIntegrationTest extends DealsIntegrationTest {

    @Autowired
    protected StatsSyncJob job;

    @Autowired
    protected Clock clock;

    @Autowired
    StatsDerived derived;

    // Each test's sync must meet only its own accounts, and no verified creator may lead another class's search.
    @BeforeEach
    @AfterEach
    protected void removeConnectedAccounts() {
        asSystem("delete from social_accounts");
        asSystem("update creator_profiles set verified = false, top_followers = null, top_engagement = null, accounts_lost = false"
                + " where verified or top_followers is not null or accounts_lost");
    }

    /** A name for a fake account that no other test uses: a platform account belongs to one creator. */
    protected static String key(String prefix) {
        return prefix + "-" + UUID.randomUUID().toString().substring(0, 8);
    }

    protected ResultActions start(Account creator, String platform) throws Exception {
        return mvc.perform(post("/api/v1/me/social-accounts/" + platform + "/connect")
                .header(HttpHeaders.AUTHORIZATION, creator.auth()));
    }

    /** The state of the sign-in the API just started, as the platform would send it back. */
    protected static String stateOf(ResultActions started) throws Exception {
        String url = JsonPath.read(started.andExpect(status().isOk()).andReturn().getResponse().getContentAsString(),
                "$.authorizeUrl");
        return url.substring(url.indexOf("state=") + "state=".length());
    }

    protected ResultActions callback(Account creator, String platform, String code, String state) throws Exception {
        return mvc.perform(post("/api/v1/social/callback/" + platform)
                .header(HttpHeaders.AUTHORIZATION, creator.auth()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"code\":\"%s\",\"state\":\"%s\"}".formatted(code, state)));
    }

    /** The whole sign-in with the fake account {@code key}; returns the connected account's id. */
    protected String connect(Account creator, String platform, String key) throws Exception {
        String state = stateOf(start(creator, platform));
        return JsonPath.read(callback(creator, platform, FakePlatformAdapter.codeFor(key), state)
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(), "$.id");
    }

    protected ResultActions reconnect(Account creator, String accountId) throws Exception {
        return mvc.perform(post("/api/v1/me/social-accounts/" + accountId + "/reconnect")
                .header(HttpHeaders.AUTHORIZATION, creator.auth()));
    }

    protected ResultActions disconnect(Account creator, String accountId) throws Exception {
        return mvc.perform(delete("/api/v1/me/social-accounts/" + accountId)
                .header(HttpHeaders.AUTHORIZATION, creator.auth()));
    }

    protected ResultActions accounts(Account creator) throws Exception {
        return mvc.perform(get("/api/v1/me/social-accounts").header(HttpHeaders.AUTHORIZATION, creator.auth()));
    }

    protected ResultActions myProfile(Account creator) throws Exception {
        return mvc.perform(get("/api/v1/me/creator-profile").header(HttpHeaders.AUTHORIZATION, creator.auth()));
    }

    protected ResultActions search(Account brand, String... query) throws Exception {
        var request = get("/api/v1/creators").header(HttpHeaders.AUTHORIZATION, brand.auth());
        for (int i = 0; i < query.length; i += 2) {
            request.param(query[i], query[i + 1]);
        }
        return mvc.perform(request);
    }

    /** Connects the fake account and then gives it these numbers, as a sync that read them would have. */
    protected String connect(Account creator, String platform, long followers, double engagementRate) throws Exception {
        String accountId = connect(creator, platform, key("acct"));
        asSystem("update social_accounts set followers = ?, engagement_rate = ?, avg_views = ? where id = ?::uuid",
                followers, java.math.BigDecimal.valueOf(engagementRate), followers / 2, accountId);
        asSystem("update stats_snapshots set followers = ?, engagement_rate = ?, avg_views = ? where account_id = ?::uuid",
                followers, java.math.BigDecimal.valueOf(engagementRate), followers / 2, accountId);
        refreshDerived(creator);
        return accountId;
    }

    protected void refreshDerived(Account creator) {
        UUID profileId = UUID.fromString(creatorProfileId(creator));
        RlsContext.asSystem(tx, () -> derived.refresh(profileId, iq.wasla.campaigns.CampaignRules.today(clock)));
    }

    protected <T> T one(String sql, Class<T> type, Object... args) {
        return RlsContext.asSystem(tx, () -> jdbc.queryForObject(sql, type, args));
    }

    protected int count(String sql, Object... args) {
        return one(sql, Integer.class, args);
    }
}
