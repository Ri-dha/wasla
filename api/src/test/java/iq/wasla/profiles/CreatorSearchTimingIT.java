package iq.wasla.profiles;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.LinkedHashMap;
import java.util.Map;

import com.jayway.jsonpath.JsonPath;

import iq.wasla.common.rls.RlsContext;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;

/**
 * NFR-02: a filtered creator search answers in under 1 second with 10,000 creators (THE-17 S-02).
 * Measured as a running database would answer: statistics gathered, and not the first call.
 */
class CreatorSearchTimingIT extends CreatorIntegrationTest {

    private static final Logger log = LoggerFactory.getLogger(CreatorSearchTimingIT.class);
    private static final int CREATORS = 10_000;
    private static final long LIMIT_MS = 1_000;

    @Test
    @DisplayName("NFR-02: with 10,000 creators every filtered search answers in under 1 second")
    void filteredSearchUnderOneSecond() throws Exception {
        Account brand = approved("BRAND", "Zain Cafe");
        seed();
        asOwner("analyze");
        try {
            Map<String, String[]> searches = new LinkedHashMap<>();
            searches.put("no filter", new String[] {});
            searches.put("niche, language, country and price",
                    new String[] {"niche", "food", "language", "ar", "country", "IQ", "priceMax", "500000"});
            searches.put("text", new String[] {"text", "street food"});
            searches.put("text and niche, page 3", new String[] {"text", "creator", "niche", "food", "page", "3"});
            searches.put("last page", new String[] {"page", "" + CREATORS});
            // THE-24, FR-15: the platform, follower and engagement filters and the two stats sorts.
            searches.put("platform", new String[] {"platform", "instagram"});
            searches.put("followers range", new String[] {"followersMin", "20000", "followersMax", "60000"});
            searches.put("engagement, sorted by engagement", new String[] {"engagementMin", "5", "sort", "engagement"});
            searches.put("sorted by followers", new String[] {"sort", "followers"});
            searches.put("platform, followers, engagement, niche and price, sorted by followers",
                    new String[] {"platform", "tiktok", "followersMin", "10000", "engagementMin", "3", "niche", "food",
                            "priceMax", "900000", "sort", "followers"});
            searches.put("platform and text, last page", new String[] {"platform", "instagram", "text", "creator", "page", "" + CREATORS});

            for (var search : searches.entrySet()) {
                var request = get("/api/v1/creators").header(HttpHeaders.AUTHORIZATION, brand.auth());
                for (int i = 0; i < search.getValue().length; i += 2) {
                    request.param(search.getValue()[i], search.getValue()[i + 1]);
                }
                mvc.perform(request).andExpect(status().isOk());
                long start = System.nanoTime();
                String body = mvc.perform(request).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
                long elapsedMs = (System.nanoTime() - start) / 1_000_000;
                int total = JsonPath.read(body, "$.total");
                log.info("NFR-02 creator search [{}]: {} ms, {} matches", search.getKey(), elapsedMs, total);

                assertThat(total).as(search.getKey()).isPositive();
                assertThat(elapsedMs).as("%s took %d ms", search.getKey(), elapsedMs).isLessThan(LIMIT_MS);
            }
        } finally {
            asSystem("delete from users where email like 'seed-%@timing.test'");
        }
    }

    /** One statement per table, as system. */
    private void seed() {
        RlsContext.asSystem(tx, () -> {
            jdbc.update("""
                    insert into users (email, role, display_name, locale, email_verified_at, review_status)
                    select 'seed-' || n || '@timing.test', 'CREATOR', 'Seed creator ' || n, 'en', now(), 'APPROVED'
                    from generate_series(1, ?) n
                    """, CREATORS);
            jdbc.update("""
                    insert into creator_profiles (user_id, display_name, bio, country, public_handle, created_at)
                    select u.id, u.display_name,
                           case when s.n % 10 = 0 then 'Street food and travel in Baghdad' else 'Daily life' end,
                           case when s.n % 5 = 0 then 'JO' else 'IQ' end,
                           'seed-timing-' || s.n, now() - make_interval(mins => s.n)
                    from users u cross join lateral (select substring(u.email from '[0-9]+')::int as n) s
                    where u.email like 'seed-%@timing.test'
                    """);
            String seeded = " from creator_profiles p"
                    + " cross join lateral (select substring(p.public_handle from '[0-9]+$')::int as n) s"
                    + " where p.public_handle like 'seed-timing-%'";
            jdbc.update("""
                    insert into creator_profile_niches (creator_profile_id, position, niche_id)
                    select p.id, 0, case when s.n % 3 = 0 then 'food'
                           else (array(select id from niches order by id))[1 + s.n % (select count(*)::int from niches)] end
                    """ + seeded);
            jdbc.update("insert into creator_profile_languages (creator_profile_id, language_id)"
                    + " select p.id, case when s.n % 2 = 0 then 'ar' else 'en' end" + seeded);
            jdbc.update("insert into rate_cards (creator_profile_id, platform, format, price)"
                    + " select p.id, 'INSTAGRAM', 'REEL', 100000 + (s.n % 50) * 20000" + seeded);
            // Four creators in five have Instagram, one in two TikTok; one account in ten is stale.
            for (String[] platform : new String[][] {{"INSTAGRAM", "s.n % 5 <> 0", "97"}, {"TIKTOK", "s.n % 2 = 0", "53"}}) {
                jdbc.update("""
                        insert into social_accounts (creator_profile_id, platform, platform_account_id, handle, connected_at,
                            last_synced_at, followers, avg_views, engagement_rate)
                        select p.id, '%1$s', 'seed-%1$s-' || s.n, '@seed' || s.n, now(),
                               now() - case when s.n %% 10 = 3 then interval '9 days' else interval '1 hour' end,
                               1000 + (s.n * %3$s) %% 99000, 500 + (s.n * %3$s) %% 40000, ((s.n * %3$s) %% 120) / 10.0
                        """.formatted(platform[0], platform[1], platform[2]) + seeded + " and " + platform[1]);
            }
            jdbc.update("""
                    update creator_profiles p
                    set verified = exists (select 1 from social_accounts a where a.creator_profile_id = p.id
                                           and a.last_synced_at > now() - interval '7 days'),
                        top_followers = (select a.followers from social_accounts a where a.creator_profile_id = p.id
                                         order by a.followers desc limit 1),
                        top_engagement = (select a.engagement_rate from social_accounts a where a.creator_profile_id = p.id
                                          order by a.followers desc limit 1)
                    where p.public_handle like 'seed-timing-%'
                    """);
            return null;
        });
    }
}
