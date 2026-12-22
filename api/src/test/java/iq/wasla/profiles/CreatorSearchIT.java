package iq.wasla.profiles;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.ResultActions;

/** PRD S1, FR-15, FR-16: creator search for brands and admins (THE-17 S-01). */
class CreatorSearchIT extends CreatorIntegrationTest {

    // Other test classes leave creators behind; a search must see only this test's own.
    @BeforeEach
    void hideCreatorsOfOtherTests() {
        asSystem("update users set status = 'SUSPENDED' where role = 'CREATOR' and status = 'ACTIVE'");
    }

    @Test
    @DisplayName("FR-15, FR-03: brands and admins search, a brand still in review too; a creator gets 403 and a visitor 401")
    void whoMaySearch() throws Exception {
        Account creator = approved("CREATOR", "Ali Eats");
        Account brandInReview = signUp("BRAND", "Zain Cafe");

        search(brandInReview.auth()).andExpect(status().isOk()).andExpect(jsonPath("$.items", hasSize(1)));
        search(adminAuth()).andExpect(status().isOk()).andExpect(jsonPath("$.items", hasSize(1)));
        search(creator.auth()).andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/creators")).andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("FR-15: a result is the creator's card: name, handle, niches, city, country, languages, lowest rate, not saved")
    void cardContent() throws Exception {
        Account brand = approved("BRAND", "Zain Cafe");
        Account creator = approved("CREATOR", "Sara Styles");
        profile(creator, "IQ", "Fashion in Erbil", List.of("fashion", "beauty"), List.of("en", "ar"));
        asSystem("update creator_profiles set city_id = 'erbil' where user_id = ?::uuid", creator.id());
        rate(creator, "INSTAGRAM", "REEL", 700_000);
        rate(creator, "TIKTOK", "VIDEO", 300_000);

        search(brand.auth())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.page").value(1))
                .andExpect(jsonPath("$.pageSize").value(12))
                .andExpect(jsonPath("$.pageCount").value(1))
                .andExpect(jsonPath("$.items[0].id").value(profileIdOf(creator)))
                .andExpect(jsonPath("$.items[0].displayName").value("Sara Styles"))
                .andExpect(jsonPath("$.items[0].publicHandle").value(handleOf(creator)))
                .andExpect(jsonPath("$.items[0].nicheIds", contains("fashion", "beauty")))
                .andExpect(jsonPath("$.items[0].cityId").value("erbil"))
                .andExpect(jsonPath("$.items[0].country").value("IQ"))
                .andExpect(jsonPath("$.items[0].languageIds", hasSize(2)))
                .andExpect(jsonPath("$.items[0].verified").value(false))
                .andExpect(jsonPath("$.items[0].accounts", empty()))
                .andExpect(jsonPath("$.items[0].primary").value(nullValue()))
                .andExpect(jsonPath("$.items[0].startingRate.platform").value("tiktok"))
                .andExpect(jsonPath("$.items[0].startingRate.format").value("video"))
                .andExpect(jsonPath("$.items[0].startingRate.price").value(300_000))
                .andExpect(jsonPath("$.items[0].saved").value(false))
                .andExpect(jsonPath("$.items[0].invitedCampaignIds", empty()))
                .andExpect(jsonPath("$.items[0].joinedAt").isNotEmpty());
    }

    @Test
    @DisplayName("FR-15: text matches the name or the bio, whatever the case; % and _ are plain characters")
    void textFilter() throws Exception {
        Account brand = approved("BRAND", "Zain Cafe");
        Account ali = approved("CREATOR", "Ali Eats");
        Account sara = approved("CREATOR", "Sara Styles");
        profile(ali, "IQ", "Street food in Baghdad, 100% honest", List.of("food"), List.of("ar"));
        profile(sara, "IQ", "Fashion in Erbil", List.of("fashion"), List.of("en"));

        search(brand.auth(), "text", "ali eat").andExpect(jsonPath("$.items[*].id", contains(profileIdOf(ali))));
        search(brand.auth(), "text", "  ERBIL ").andExpect(jsonPath("$.items[*].id", contains(profileIdOf(sara))));
        search(brand.auth(), "text", "100%").andExpect(jsonPath("$.items[*].id", contains(profileIdOf(ali))));
        search(brand.auth(), "text", "%").andExpect(jsonPath("$.items[*].id", contains(profileIdOf(ali))));
        search(brand.auth(), "text", "_").andExpect(jsonPath("$.items", empty())).andExpect(jsonPath("$.total").value(0));
        search(brand.auth(), "text", " ").andExpect(jsonPath("$.items", hasSize(2)));
    }

    @Test
    @DisplayName("FR-15: the niche, country, language and highest starting price filters, alone and together")
    void filters() throws Exception {
        Account brand = approved("BRAND", "Zain Cafe");
        Account ali = approved("CREATOR", "Ali Eats");
        Account sara = approved("CREATOR", "Sara Styles");
        Account omar = approved("CREATOR", "Omar Cooks");
        profile(ali, "IQ", "Food", List.of("food", "travel"), List.of("ar"));
        profile(sara, "IQ", "Fashion", List.of("fashion"), List.of("en", "ckb"));
        profile(omar, "JO", "Food", List.of("food"), List.of("ar", "en"));
        rate(ali, "INSTAGRAM", "REEL", 500_000);
        rate(ali, "INSTAGRAM", "STORY", 150_000);
        rate(sara, "INSTAGRAM", "POST", 400_000);
        String aliId = profileIdOf(ali);
        String saraId = profileIdOf(sara);
        String omarId = profileIdOf(omar);

        search(brand.auth(), "niche", "food").andExpect(jsonPath("$.items[*].id", contains(omarId, aliId)));
        search(brand.auth(), "niche", "travel").andExpect(jsonPath("$.items[*].id", contains(aliId)));
        search(brand.auth(), "niche", "gaming").andExpect(jsonPath("$.items", empty()));
        search(brand.auth(), "country", "IQ").andExpect(jsonPath("$.items[*].id", contains(saraId, aliId)));
        search(brand.auth(), "country", "JO").andExpect(jsonPath("$.items[*].id", contains(omarId)));
        search(brand.auth(), "language", "en").andExpect(jsonPath("$.items[*].id", contains(omarId, saraId)));
        search(brand.auth(), "language", "ckb").andExpect(jsonPath("$.items[*].id", contains(saraId)));
        search(brand.auth(), "priceMax", "150000").andExpect(jsonPath("$.items[*].id", contains(aliId)));
        search(brand.auth(), "priceMax", "400000").andExpect(jsonPath("$.items[*].id", contains(saraId, aliId)));
        search(brand.auth(), "priceMax", "149999").andExpect(jsonPath("$.items", empty()));
        search(brand.auth(), "niche", "food", "language", "ar", "country", "IQ", "priceMax", "200000", "text", "eats")
                .andExpect(jsonPath("$.items[*].id", contains(aliId)));
        search(brand.auth(), "niche", "food", "language", "ckb").andExpect(jsonPath("$.items", empty()));

        for (String bad : new String[] {"0", "-5", "1.5"}) {
            search(brand.auth(), "priceMax", bad)
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("validation_failed"))
                    .andExpect(jsonPath("$.fields.priceMax").isNotEmpty());
        }
    }

    @Test
    @DisplayName("FR-15: newest first, 12 to a page; a page past the end answers the last one")
    void paging() throws Exception {
        Account brand = approved("BRAND", "Zain Cafe");
        String[] ids = new String[13];
        for (int i = 0; i < ids.length; i++) {
            ids[i] = profileIdOf(approved("CREATOR", "Creator " + i));
        }

        search(brand.auth())
                .andExpect(jsonPath("$.total").value(13))
                .andExpect(jsonPath("$.pageCount").value(2))
                .andExpect(jsonPath("$.items", hasSize(12)))
                .andExpect(jsonPath("$.items[0].id").value(ids[12]))
                .andExpect(jsonPath("$.items[11].id").value(ids[1]));
        search(brand.auth(), "page", "2")
                .andExpect(jsonPath("$.page").value(2))
                .andExpect(jsonPath("$.items[*].id", contains(ids[0])));
        search(brand.auth(), "page", "9").andExpect(jsonPath("$.page").value(2)).andExpect(jsonPath("$.items", hasSize(1)));
        search(brand.auth(), "page", "0").andExpect(jsonPath("$.page").value(1));
        search(brand.auth(), "pageSize", "5", "page", "3")
                .andExpect(jsonPath("$.pageSize").value(5))
                .andExpect(jsonPath("$.pageCount").value(3))
                .andExpect(jsonPath("$.items[*].id", contains(ids[2], ids[1], ids[0])));
    }

    @Test
    @DisplayName("FR-16, FR-04: a suspended creator and one not yet approved never appear, for a brand or an admin")
    void suspendedAndUnapprovedAreAbsent() throws Exception {
        Account brand = approved("BRAND", "Zain Cafe");
        Account shown = approved("CREATOR", "Ali Eats");
        Account suspended = approved("CREATOR", "Sara Styles");
        Account pending = signUp("CREATOR", "Omar Cooks");
        Account rejected = signUp("CREATOR", "Noor Vlogs");
        setStatus(suspended, "SUSPENDED");
        review(rejected, "REJECTED");
        String admin = adminAuth();

        for (String auth : new String[] {brand.auth(), admin}) {
            search(auth).andExpect(jsonPath("$.total").value(1))
                    .andExpect(jsonPath("$.items[*].id", contains(profileIdOf(shown))));
            search(auth, "text", "Sara").andExpect(jsonPath("$.items", empty()));
        }

        setStatus(suspended, "ACTIVE");
        review(pending, "APPROVED");
        search(brand.auth()).andExpect(jsonPath("$.total").value(3));
    }

    private ResultActions search(String auth, String... query) throws Exception {
        var request = get("/api/v1/creators").header(HttpHeaders.AUTHORIZATION, auth);
        for (int i = 0; i < query.length; i += 2) {
            request.param(query[i], query[i + 1]);
        }
        return mvc.perform(request);
    }

    private void profile(Account creator, String country, String bio, List<String> niches, List<String> languages) {
        String id = profileIdOf(creator);
        asSystem("update creator_profiles set country = ?, bio = ? where id = ?::uuid", country, bio, id);
        for (int i = 0; i < niches.size(); i++) {
            asSystem("insert into creator_profile_niches (creator_profile_id, position, niche_id) values (?::uuid, ?, ?)",
                    id, i, niches.get(i));
        }
        languages.forEach(language -> asSystem(
                "insert into creator_profile_languages (creator_profile_id, language_id) values (?::uuid, ?)", id, language));
    }

    private void rate(Account creator, String platform, String format, long price) {
        asSystem("insert into rate_cards (creator_profile_id, platform, format, price) values (?::uuid, ?, ?, ?)",
                profileIdOf(creator), platform, format, price);
    }
}
