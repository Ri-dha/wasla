package iq.wasla.campaigns;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import com.jayway.jsonpath.JsonPath;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** PRD C3, FR-10, FR-03: a creator browses open campaigns with filters, sorts and pages (AP-02). */
class CampaignBrowseIT extends CampaignsIntegrationTest {

    private static final String BROWSE = "/api/v1/campaigns";

    @Test
    @DisplayName("FR-10, FR-03: drafts, closed campaigns, campaigns past their deadline and campaigns of suspended or unapproved brands never appear")
    void onlyOpenCampaignsOfVisibleBrands() throws Exception {
        Account brand = approved("BRAND", "Zain Cafe");
        Account suspended = approved("BRAND", "Suspended brand");
        Account pending = approved("BRAND", "Pending brand");
        Account rejected = approved("BRAND", "Rejected brand");
        Account creator = signUp("CREATOR", "Ali Eats");

        String open = campaign(brand, new Spec());
        campaign(brand, with(spec -> spec.state = "DRAFT"));
        campaign(brand, with(spec -> spec.state = "CLOSED"));
        campaign(brand, with(spec -> spec.deadline = TODAY.minusDays(1)));
        String lastDay = campaign(brand, with(spec -> spec.deadline = TODAY));
        campaign(suspended, new Spec());
        campaign(pending, new Spec());
        campaign(rejected, new Spec());
        asSystem("update users set status = 'SUSPENDED' where id = ?::uuid", suspended.id());
        asSystem("update users set review_status = 'PENDING' where id = ?::uuid", pending.id());
        asSystem("update users set review_status = 'REJECTED' where id = ?::uuid", rejected.id());

        browse(creator, "")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(2))
                .andExpect(jsonPath("$.items[*].campaign.id", contains(lastDay, open)))
                .andExpect(jsonPath("$.items[0].closesInDays").value(0))
                .andExpect(jsonPath("$.items[1].closesInDays").value(10));
    }

    @Test
    @DisplayName("PRD C3, C4: a listing carries the campaign, its brand, the creator's own application, and is eligible whatever the follower minimum")
    void listingShape() throws Exception {
        Account brand = approved("BRAND", "Zain Cafe");
        Account creator = approved("CREATOR", "Ali Eats");
        Account other = approved("CREATOR", "Sara Travels");
        asSystem("update brand_profiles set city_id = 'baghdad', industry_id = 'food_drink', website = 'https://zain.example' where user_id = ?::uuid",
                brand.id());
        String id = campaign(brand, with(spec -> spec.followerMin = 50_000));

        browse(creator, "")
                .andExpect(jsonPath("$.items", hasSize(1)))
                .andExpect(jsonPath("$.items[0].campaign.id").value(id))
                .andExpect(jsonPath("$.items[0].campaign.title").value("Eid sweets box"))
                .andExpect(jsonPath("$.items[0].campaign.platforms", contains("instagram")))
                .andExpect(jsonPath("$.items[0].campaign.deliverableTypes", contains("reel")))
                .andExpect(jsonPath("$.items[0].campaign.followerMin").value(50000))
                .andExpect(jsonPath("$.items[0].campaign.state").value("open"))
                .andExpect(jsonPath("$.items[0].brand.id").value(brandProfileId(brand)))
                .andExpect(jsonPath("$.items[0].brand.userId").value(brand.id()))
                .andExpect(jsonPath("$.items[0].brand.name").value("Zain Cafe"))
                .andExpect(jsonPath("$.items[0].brand.logo").value(nullValue()))
                .andExpect(jsonPath("$.items[0].brand.cityId").value("baghdad"))
                .andExpect(jsonPath("$.items[0].brand.industryId").value("food_drink"))
                .andExpect(jsonPath("$.items[0].brand.website").value("https://zain.example"))
                .andExpect(jsonPath("$.items[0].myApplication").value(nullValue()))
                .andExpect(jsonPath("$.items[0].eligible").value(true))
                .andExpect(jsonPath("$.items[0].closesInDays").value(10))
                .andExpect(jsonPath("$.page").value(1))
                .andExpect(jsonPath("$.pageSize").value(6))
                .andExpect(jsonPath("$.pageCount").value(1));

        String application = applied(creator, id);
        browse(creator, "")
                .andExpect(jsonPath("$.items[0].myApplication.id").value(application))
                .andExpect(jsonPath("$.items[0].myApplication.state").value("applied"))
                .andExpect(jsonPath("$.items[0].myApplication.dealId").value(nullValue()));
        browse(other, "").andExpect(jsonPath("$.items[0].myApplication").value(nullValue()));

        withdraw(creator, application).andExpect(status().isOk());
        browse(creator, "").andExpect(jsonPath("$.items[0].myApplication.state").value("withdrawn"));
    }

    @Test
    @DisplayName("FR-10: text matches the title, summary or brief whatever the case, and its wildcards are plain characters")
    void textFilter() throws Exception {
        Account brand = approved("BRAND", "Zain Cafe");
        Account creator = signUp("CREATOR", "Ali Eats");
        String title = campaign(brand, with(spec -> spec.title = "Ramadan Lanterns"));
        String summary = campaign(brand, with(spec -> spec.summary = "A lantern on every table"));
        String brief = campaign(brand, with(spec -> spec.brief = "Film the LANTERN at night."));
        String percent = campaign(brand, with(spec -> spec.title = "100% cotton_shirts"));

        assertThat(ids(browse(creator, "?text=lantern"))).containsExactlyInAnyOrder(title, summary, brief);
        assertThat(ids(browse(creator, "?text=  RAMADAN "))).containsExactly(title);
        assertThat(ids(browse(creator, "?text=100%"))).containsExactly(percent);
        assertThat(ids(browse(creator, "?text=%"))).containsExactly(percent);
        assertThat(ids(browse(creator, "?text=cotton_"))).containsExactly(percent);
        assertThat(ids(browse(creator, "?text=_"))).containsExactly(percent);
        assertThat(ids(browse(creator, "?text=nothing like it"))).isEmpty();
        assertThat(ids(browse(creator, "?text="))).hasSize(4);
    }

    @Test
    @DisplayName("FR-10: platform, niche, budget band and country each narrow the list, and combine")
    void filters() throws Exception {
        Account brand = approved("BRAND", "Zain Cafe");
        Account creator = signUp("CREATOR", "Ali Eats");
        String reel = campaign(brand, with(spec -> {
            spec.budgetMin = 100_000;
            spec.budgetMax = 500_000;
        }));
        String video = campaign(brand, with(spec -> {
            spec.platforms = List.of("TIKTOK", "YOUTUBE");
            spec.types = List.of("VIDEO");
            spec.niches = List.of("travel", "tech");
            spec.budgetMin = 400_000;
            spec.budgetMax = 1_000_000;
        }));
        String abroad = campaign(brand, with(spec -> {
            spec.country = "JO";
            spec.budgetMin = 400_000;
            spec.budgetMax = 1_000_001;
        }));

        assertThat(ids(browse(creator, "?platform=instagram"))).containsExactlyInAnyOrder(reel, abroad);
        assertThat(ids(browse(creator, "?platform=tiktok"))).containsExactly(video);
        assertThat(ids(browse(creator, "?platform=youtube"))).containsExactly(video);
        assertThat(ids(browse(creator, "?niche=food"))).containsExactlyInAnyOrder(reel, abroad);
        assertThat(ids(browse(creator, "?niche=tech"))).containsExactly(video);
        assertThat(ids(browse(creator, "?niche=no-such-niche"))).isEmpty();
        assertThat(ids(browse(creator, "?budget=up_to_500k"))).containsExactly(reel);
        assertThat(ids(browse(creator, "?budget=500k_to_1m"))).containsExactly(video);
        assertThat(ids(browse(creator, "?budget=over_1m"))).containsExactly(abroad);
        assertThat(ids(browse(creator, "?country=IQ"))).containsExactlyInAnyOrder(reel, video);
        assertThat(ids(browse(creator, "?country=JO"))).containsExactly(abroad);
        assertThat(ids(browse(creator, "?platform=instagram&niche=food&country=IQ&budget=up_to_500k&text=eid"))).containsExactly(reel);
        assertThat(ids(browse(creator, "?platform=instagram&niche=travel"))).isEmpty();

        for (String bad : new String[] {"platform=facebook", "budget=cheap", "sort=random"}) {
            browse(creator, "?" + bad)
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("validation_failed"))
                    .andExpect(jsonPath("$.fields." + bad.substring(0, bad.indexOf('='))).isNotEmpty());
        }
    }

    @Test
    @DisplayName("FR-10: sorted by closing soon unless asked for newest or highest budget")
    void sorts() throws Exception {
        Account brand = approved("BRAND", "Zain Cafe");
        Account creator = signUp("CREATOR", "Ali Eats");
        Instant now = Instant.now();
        String soonCheapOld = campaign(brand, with(spec -> {
            spec.deadline = TODAY.plusDays(2);
            spec.budgetMax = 300_000;
            spec.publishedAt = now.minusSeconds(3000);
        }));
        String laterRichNew = campaign(brand, with(spec -> {
            spec.deadline = TODAY.plusDays(20);
            spec.budgetMax = 900_000;
            spec.publishedAt = now.minusSeconds(1000);
        }));
        String middle = campaign(brand, with(spec -> {
            spec.deadline = TODAY.plusDays(9);
            spec.budgetMax = 600_000;
            spec.publishedAt = now.minusSeconds(2000);
        }));

        assertThat(ids(browse(creator, ""))).containsExactly(soonCheapOld, middle, laterRichNew);
        assertThat(ids(browse(creator, "?sort=closing_soon"))).containsExactly(soonCheapOld, middle, laterRichNew);
        assertThat(ids(browse(creator, "?sort=newest"))).containsExactly(laterRichNew, middle, soonCheapOld);
        assertThat(ids(browse(creator, "?sort=highest_budget"))).containsExactly(laterRichNew, middle, soonCheapOld);
    }

    @Test
    @DisplayName("FR-10: six to a page unless asked, at most fifty, and a page past the end is the last page")
    void paging() throws Exception {
        Account brand = approved("BRAND", "Zain Cafe");
        Account creator = signUp("CREATOR", "Ali Eats");
        for (int i = 1; i <= 8; i++) {
            LocalDate deadline = TODAY.plusDays(i);
            campaign(brand, with(spec -> spec.deadline = deadline));
        }

        browse(creator, "")
                .andExpect(jsonPath("$.items", hasSize(6)))
                .andExpect(jsonPath("$.total").value(8))
                .andExpect(jsonPath("$.page").value(1))
                .andExpect(jsonPath("$.pageSize").value(6))
                .andExpect(jsonPath("$.pageCount").value(2));
        browse(creator, "?page=2")
                .andExpect(jsonPath("$.items", hasSize(2)))
                .andExpect(jsonPath("$.items[1].closesInDays").value(8))
                .andExpect(jsonPath("$.page").value(2));
        browse(creator, "?page=9").andExpect(jsonPath("$.items", hasSize(2))).andExpect(jsonPath("$.page").value(2));
        browse(creator, "?page=0").andExpect(jsonPath("$.items", hasSize(6))).andExpect(jsonPath("$.page").value(1));
        browse(creator, "?pageSize=3&page=3")
                .andExpect(jsonPath("$.items", hasSize(2)))
                .andExpect(jsonPath("$.pageSize").value(3))
                .andExpect(jsonPath("$.pageCount").value(3));
        browse(creator, "?pageSize=500").andExpect(jsonPath("$.items", hasSize(8))).andExpect(jsonPath("$.pageSize").value(50));
        browse(creator, "?text=nothing").andExpect(jsonPath("$.total").value(0)).andExpect(jsonPath("$.pageCount").value(1));
    }

    @Test
    @DisplayName("FR-12: a campaign is listed through the end of its deadline day in Baghdad, and gone after midnight")
    void deadlineDayInBaghdad() throws Exception {
        Account brand = approved("BRAND", "Zain Cafe");
        Account creator = signUp("CREATOR", "Ali Eats");
        String id = campaign(brand, with(spec -> spec.deadline = LocalDate.parse("2027-03-20")));

        TestClock.setBaghdad("2027-03-18T12:00:00");
        browse(creator, "").andExpect(jsonPath("$.items[0].closesInDays").value(2));
        TestClock.setBaghdad("2027-03-20T23:59:00");
        browse(creator, "").andExpect(jsonPath("$.items[0].campaign.id").value(id))
                .andExpect(jsonPath("$.items[0].closesInDays").value(0));
        TestClock.setBaghdad("2027-03-21T00:01:00");
        browse(creator, "").andExpect(jsonPath("$.total").value(0));
    }

    @Test
    @DisplayName("FR-03: browsing is for creators: a brand and an admin get 403, no token 401")
    void creatorsOnly() throws Exception {
        Account brand = approved("BRAND", "Zain Cafe");

        mvc.perform(get(BROWSE).header(HttpHeaders.AUTHORIZATION, brand.auth())).andExpect(status().isForbidden());
        mvc.perform(get(BROWSE).header(HttpHeaders.AUTHORIZATION, adminAuth())).andExpect(status().isForbidden());
        mvc.perform(get(BROWSE)).andExpect(status().isUnauthorized());
    }

    private ResultActions browse(Account creator, String query) throws Exception {
        MockHttpServletRequestBuilder request = get(BROWSE).header(HttpHeaders.AUTHORIZATION, creator.auth());
        for (String pair : query.isEmpty() ? new String[0] : query.substring(1).split("&")) {
            request.param(pair.substring(0, pair.indexOf('=')), pair.substring(pair.indexOf('=') + 1));
        }
        return mvc.perform(request);
    }

    private static List<String> ids(ResultActions result) throws Exception {
        return JsonPath.read(result.andExpect(status().isOk()).andReturn().getResponse().getContentAsString(),
                "$.items[*].campaign.id");
    }

    private static Spec with(java.util.function.Consumer<Spec> change) {
        Spec spec = new Spec();
        change.accept(spec);
        return spec;
    }
}
