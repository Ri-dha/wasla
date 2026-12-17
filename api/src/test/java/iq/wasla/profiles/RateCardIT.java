package iq.wasla.profiles;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;

import com.jayway.jsonpath.JsonPath;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

/** FR-05, FR-03, PRD A4: the rate card endpoints, end to end. */
class RateCardIT extends CreatorIntegrationTest {

    private static final String RATES = "/api/v1/me/rate-cards";

    @Test
    @DisplayName("FR-05: a creator adds, lists, changes and removes rates, and the profile carries them")
    void creatorBuildsARateCard() throws Exception {
        Account creator = signUp("CREATOR", "Rates");
        String profileId = profileIdOf(creator);

        String reel = idOf(add(creator, rate("instagram", "reel", "250000", null))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.creatorId").value(profileId))
                .andExpect(jsonPath("$.platform").value("instagram"))
                .andExpect(jsonPath("$.format").value("reel"))
                .andExpect(jsonPath("$.price").value(250000))
                .andExpect(jsonPath("$.quantity").value(1)));
        String story = idOf(add(creator, rate("instagram", "story", "90000.00", "3"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.price").value(90000))
                .andExpect(jsonPath("$.quantity").value(3)));

        mvc.perform(get(RATES).header(HttpHeaders.AUTHORIZATION, creator.auth()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].id", contains(reel, story)));

        // A change without a quantity keeps the one the rate has.
        change(creator, story, rate("instagram", "story", "120000", null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(story))
                .andExpect(jsonPath("$.price").value(120000))
                .andExpect(jsonPath("$.quantity").value(3));
        change(creator, reel, rate("tiktok", "video", "300000", "2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.platform").value("tiktok"))
                .andExpect(jsonPath("$.format").value("video"))
                .andExpect(jsonPath("$.quantity").value(2));

        mvc.perform(get("/api/v1/me/creator-profile").header(HttpHeaders.AUTHORIZATION, creator.auth()))
                .andExpect(jsonPath("$.rateCards[*].id", contains(reel, story)))
                .andExpect(jsonPath("$.completeness.missing", contains("photo", "bio", "niches", "account", "rate_for_every_account")))
                .andExpect(jsonPath("$.completeness.platformsWithoutRate", contains("youtube")))
                .andExpect(jsonPath("$.completeness.percent").value(0));

        mvc.perform(delete(RATES + "/" + reel).header(HttpHeaders.AUTHORIZATION, creator.auth()))
                .andExpect(status().isNoContent());
        mvc.perform(get(RATES).header(HttpHeaders.AUTHORIZATION, creator.auth()))
                .andExpect(jsonPath("$[*].id", contains(story)));
    }

    @Test
    @DisplayName("FR-05: a second rate for the same platform and format is refused on the field 'format'")
    void duplicatePlatformAndFormatIsRefused() throws Exception {
        Account creator = signUp("CREATOR", "Dup");
        add(creator, rate("instagram", "reel", "100000", null)).andExpect(status().isCreated());
        String story = idOf(add(creator, rate("instagram", "story", "50000", null)));

        refused(add(creator, rate("instagram", "reel", "200000", null)), "format");
        refused(change(creator, story, rate("instagram", "reel", "50000", null)), "format");
        // Saving a rate onto its own platform and format is not a duplicate.
        change(creator, story, rate("instagram", "story", "60000", null)).andExpect(status().isOk());

        mvc.perform(get(RATES).header(HttpHeaders.AUTHORIZATION, creator.auth())).andExpect(jsonPath("$", hasSize(2)));
    }

    @Test
    @DisplayName("FR-05: whole positive dinars up to a billion, 1 to 20 pieces, a known platform and a format it has")
    void invalidRatesAreRefusedByField() throws Exception {
        Account creator = signUp("CREATOR", "Checks");

        for (String price : new String[] {"0", "-5", "1500.5", "1000000001", "null", "1e400"}) {
            refused(add(creator, rate("instagram", "reel", price, null)), "price");
        }
        add(creator, rate("instagram", "reel", "1000000000", null)).andExpect(status().isCreated());
        refused(add(creator, rate("instagram", "story", "1000", "0")), "quantity");
        refused(add(creator, rate("instagram", "story", "1000", "21")), "quantity");
        refused(add(creator, rate("facebook", "post", "1000", null)), "platform");
        refused(add(creator, rate("INSTAGRAM", "post", "1000", null)), "platform");
        refused(add(creator, rate("instagram", "carousel", "1000", null)), "format");
        refused(add(creator, rate("tiktok", "reel", "1000", null)), "format");
        refused(add(creator, rate("youtube", "story", "1000", null)), "format");
        mvc.perform(post(RATES).header(HttpHeaders.AUTHORIZATION, creator.auth()).contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("validation_failed"));

        mvc.perform(get(RATES).header(HttpHeaders.AUTHORIZATION, creator.auth())).andExpect(jsonPath("$", hasSize(1)));
    }

    @Test
    @DisplayName("FR-03: someone else's rate, an unknown id and a brand's request are answered 'not found'; no token is 401")
    void anotherCreatorsRateIsNotFound() throws Exception {
        Account creator = approved("CREATOR", "Mine");
        Account other = approved("CREATOR", "Theirs");
        Account brand = approved("BRAND", "Brand");
        String rateId = idOf(add(creator, rate("youtube", "video", "400000", null)));

        for (String id : new String[] {rateId, UUID.randomUUID().toString(), "not-an-id"}) {
            change(other, id, rate("youtube", "video", "1", null))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.code").value("rate_card_not_found"));
            mvc.perform(delete(RATES + "/" + id).header(HttpHeaders.AUTHORIZATION, other.auth()))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.code").value("rate_card_not_found"));
        }
        mvc.perform(get(RATES).header(HttpHeaders.AUTHORIZATION, other.auth())).andExpect(jsonPath("$", empty()));
        mvc.perform(get(RATES).header(HttpHeaders.AUTHORIZATION, creator.auth()))
                .andExpect(jsonPath("$[0].price").value(400000));

        mvc.perform(get(RATES).header(HttpHeaders.AUTHORIZATION, brand.auth()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("profile_not_found"));
        add(brand, rate("youtube", "video", "1000", null))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("profile_not_found"));
        mvc.perform(get(RATES)).andExpect(status().isUnauthorized());

        // A brand sees the rate card on the creator's profile once the account is approved.
        mvc.perform(get("/api/v1/creators/" + profileIdOf(creator)).header(HttpHeaders.AUTHORIZATION, brand.auth()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.rateCards[0].id").value(rateId));
    }

    private void refused(ResultActions result, String field) throws Exception {
        result.andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("validation_failed"))
                .andExpect(jsonPath("$.fields." + field).exists());
    }

    private ResultActions add(Account account, String body) throws Exception {
        return mvc.perform(post(RATES).header(HttpHeaders.AUTHORIZATION, account.auth())
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private ResultActions change(Account account, String id, String body) throws Exception {
        return mvc.perform(put(RATES + "/" + id).header(HttpHeaders.AUTHORIZATION, account.auth())
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private static String idOf(ResultActions result) throws Exception {
        return JsonPath.read(result.andReturn().getResponse().getContentAsString(), "$.id");
    }

    private static String rate(String platform, String format, String price, String quantity) {
        return "{\"platform\":\"%s\",\"format\":\"%s\",\"price\":%s%s}".formatted(platform, format, price,
                quantity == null ? "" : ",\"quantity\":" + quantity);
    }
}
