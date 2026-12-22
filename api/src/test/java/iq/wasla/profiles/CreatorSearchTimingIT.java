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
            return null;
        });
    }
}
