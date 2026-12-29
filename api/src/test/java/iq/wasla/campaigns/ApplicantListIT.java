package iq.wasla.campaigns;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import iq.wasla.common.rls.RlsContext;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.ResultActions;

/** PRD C5, FR-03, FR-13: the applicant list of a campaign for its brand (THE-16 AP-09). */
class ApplicantListIT extends CampaignsIntegrationTest {

    @Test
    @DisplayName("FR-13: each tab shows its states, a withdrawn application is in none, and the counts cover the campaign")
    void tabs() throws Exception {
        Account brand = approved("BRAND", "Zain Cafe");
        String campaign = campaign(brand, new Spec());
        String applied = applied(approved("CREATOR", "Ali Eats"), campaign);
        String shortlisted = inState("SHORTLISTED", applied(approved("CREATOR", "Sara Travels"), campaign));
        String accepted = inState("ACCEPTED", applied(approved("CREATOR", "Omar Cooks"), campaign));
        String rejected = inState("REJECTED", applied(approved("CREATOR", "Noor Bakes"), campaign));
        inState("WITHDRAWN", applied(approved("CREATOR", "Huda Grills"), campaign));

        applicants(brand, campaign)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[*].application.id", containsInAnyOrder(applied, shortlisted, accepted)))
                .andExpect(jsonPath("$.total").value(3))
                .andExpect(jsonPath("$.counts.applicants").value(3))
                .andExpect(jsonPath("$.counts.newApplicants").value(2))
                .andExpect(jsonPath("$.counts.newVerifiedApplicants").value(0))
                .andExpect(jsonPath("$.counts.shortlisted").value(1))
                .andExpect(jsonPath("$.counts.invited").value(0))
                .andExpect(jsonPath("$.counts.rejected").value(1))
                .andExpect(jsonPath("$.counts.deals").value(0))
                .andExpect(jsonPath("$.counts.dealsInProgress").value(0));
        applicants(brand, campaign, "tab", "applicants")
                .andExpect(jsonPath("$.items[*].application.id", containsInAnyOrder(applied, shortlisted, accepted)));
        applicants(brand, campaign, "tab", "shortlist")
                .andExpect(jsonPath("$.items[*].application.id", contains(shortlisted)))
                .andExpect(jsonPath("$.items[0].application.state").value("shortlisted"))
                .andExpect(jsonPath("$.counts.applicants").value(3));
        applicants(brand, campaign, "tab", "rejected")
                .andExpect(jsonPath("$.items[*].application.id", contains(rejected)));
        applicants(brand, campaign, "tab", "invited")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items", hasSize(0)))
                .andExpect(jsonPath("$.total").value(0))
                .andExpect(jsonPath("$.pageCount").value(1));
        invalid(applicants(brand, campaign, "tab", "withdrawn"), "tab");
    }

    @Test
    @DisplayName("FR-13: a row carries the pitch, the price and the creator's card: profile, niches, city, languages and lowest rate, no follower stats")
    void rowAndCard() throws Exception {
        Account brand = approved("BRAND", "Zain Cafe");
        Account creator = approved("CREATOR", "Yusuf Rowcard");
        Account hidden = approved("CREATOR", "Zahra Rowcard");
        String profile = creatorProfileId(creator);
        UUID photo = RlsContext.asSystem(tx, () -> jdbc.queryForObject("""
                insert into files (owner_id, purpose, object_key, original_name, content_type, size_bytes)
                values (?::uuid, 'AVATAR', ?, 'ali.png', 'image/png', 10) returning id
                """, UUID.class, creator.id(), "avatars/" + UUID.randomUUID()));
        asSystem("update creator_profiles set city_id = 'baghdad', photo_file_id = ? where id = ?::uuid", photo, profile);
        asSystem("insert into creator_profile_niches (creator_profile_id, position, niche_id) values (?::uuid, 0, 'food'), (?::uuid, 1, 'beauty')",
                profile, profile);
        asSystem("insert into creator_profile_languages (creator_profile_id, language_id) values (?::uuid, 'en'), (?::uuid, 'ar')",
                profile, profile);
        asSystem("""
                insert into rate_cards (creator_profile_id, platform, format, price)
                values (?::uuid, 'INSTAGRAM', 'REEL', 300000), (?::uuid, 'TIKTOK', 'VIDEO', 150000)
                """, profile, profile);
        asSystem("update creator_profiles set public_profile_enabled = false where user_id = ?::uuid", hidden.id());
        String campaign = campaign(brand, new Spec());
        String application = applied(creator, campaign);
        applied(hidden, campaign);

        applicants(brand, campaign, "text", "Yusuf")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items", hasSize(1)))
                .andExpect(jsonPath("$.items[0].application.id").value(application))
                .andExpect(jsonPath("$.items[0].application.campaignId").value(campaign))
                .andExpect(jsonPath("$.items[0].application.creatorId").value(profile))
                .andExpect(jsonPath("$.items[0].application.state").value("applied"))
                .andExpect(jsonPath("$.items[0].application.pitch").value("I film food every week."))
                .andExpect(jsonPath("$.items[0].application.proposedPrice").value(250000))
                .andExpect(jsonPath("$.items[0].application.createdAt").isNotEmpty())
                .andExpect(jsonPath("$.items[0].application.dealId").value(nullValue()))
                .andExpect(jsonPath("$.items[0].creator.id").value(profile))
                .andExpect(jsonPath("$.items[0].creator.displayName").value("Yusuf Rowcard"))
                .andExpect(jsonPath("$.items[0].creator.publicHandle").value("yusuf-rowcard"))
                .andExpect(jsonPath("$.items[0].creator.photo.url").value("/api/v1/public/files/" + photo))
                .andExpect(jsonPath("$.items[0].creator.nicheIds", contains("food", "beauty")))
                .andExpect(jsonPath("$.items[0].creator.cityId").value("baghdad"))
                .andExpect(jsonPath("$.items[0].creator.country").value("IQ"))
                .andExpect(jsonPath("$.items[0].creator.languageIds", contains("ar", "en")))
                .andExpect(jsonPath("$.items[0].creator.verified").value(false))
                .andExpect(jsonPath("$.items[0].creator.accounts", hasSize(0)))
                .andExpect(jsonPath("$.items[0].creator.primary").value(nullValue()))
                .andExpect(jsonPath("$.items[0].creator.startingRate.platform").value("tiktok"))
                .andExpect(jsonPath("$.items[0].creator.startingRate.format").value("video"))
                .andExpect(jsonPath("$.items[0].creator.startingRate.price").value(150000))
                .andExpect(jsonPath("$.items[0].creator.joinedAt").isNotEmpty());
        applicants(brand, campaign, "text", "Zahra")
                .andExpect(jsonPath("$.items[0].creator.displayName").value("Zahra Rowcard"))
                .andExpect(jsonPath("$.items[0].creator.publicHandle").value(nullValue()))
                .andExpect(jsonPath("$.items[0].creator.photo").value(nullValue()))
                .andExpect(jsonPath("$.items[0].creator.cityId").value(""))
                .andExpect(jsonPath("$.items[0].creator.nicheIds", hasSize(0)))
                .andExpect(jsonPath("$.items[0].creator.startingRate").value(nullValue()));
    }

    @Test
    @DisplayName("FR-13: the search matches part of the creator's name in any case and takes % and _ as plain text")
    void search() throws Exception {
        Account brand = approved("BRAND", "Zain Cafe");
        String campaign = campaign(brand, new Spec());
        String ali = applied(approved("CREATOR", "Ali Eats"), campaign);
        String sara = applied(approved("CREATOR", "Sara Eats 100%"), campaign);
        inState("REJECTED", applied(approved("CREATOR", "Ali Rejected"), campaign));

        applicants(brand, campaign, "text", " eATs ")
                .andExpect(jsonPath("$.items[*].application.id", containsInAnyOrder(ali, sara)))
                .andExpect(jsonPath("$.total").value(2))
                .andExpect(jsonPath("$.counts.applicants").value(2));
        applicants(brand, campaign, "text", "100%").andExpect(jsonPath("$.items[*].application.id", contains(sara)));
        applicants(brand, campaign, "text", "A_i").andExpect(jsonPath("$.items", hasSize(0)));
        applicants(brand, campaign, "text", "%").andExpect(jsonPath("$.items[*].application.id", contains(sara)));
        applicants(brand, campaign, "text", "ali", "tab", "rejected").andExpect(jsonPath("$.items", hasSize(1)));
        applicants(brand, campaign, "text", "nobody")
                .andExpect(jsonPath("$.items", hasSize(0)))
                .andExpect(jsonPath("$.total").value(0));
    }

    @Test
    @DisplayName("FR-13: newest first unless sorted by price, lowest first")
    void sorts() throws Exception {
        Account brand = approved("BRAND", "Zain Cafe");
        String campaign = campaign(brand, new Spec());
        String oldest = sentMinutesAgo(30, applied(approved("CREATOR", "Ali Eats"), campaign, 300_000));
        String middle = sentMinutesAgo(20, applied(approved("CREATOR", "Sara Travels"), campaign, 100_000));
        String newest = sentMinutesAgo(10, applied(approved("CREATOR", "Omar Cooks"), campaign, 200_000));

        applicants(brand, campaign).andExpect(jsonPath("$.items[*].application.id", contains(newest, middle, oldest)));
        applicants(brand, campaign, "sort", "newest")
                .andExpect(jsonPath("$.items[*].application.id", contains(newest, middle, oldest)));
        applicants(brand, campaign, "sort", "price")
                .andExpect(jsonPath("$.items[*].application.id", contains(middle, newest, oldest)));
        // THE-24: followers and engagement are sorts now; with no connected account they fall back to newest.
        applicants(brand, campaign, "sort", "followers")
                .andExpect(jsonPath("$.items[*].application.id", contains(newest, middle, oldest)));
        invalid(applicants(brand, campaign, "sort", "views"), "sort");
    }

    @Test
    @DisplayName("FR-13: five to a page unless asked otherwise; a page past the end answers the last one")
    void paging() throws Exception {
        Account brand = approved("BRAND", "Zain Cafe");
        String campaign = campaign(brand, new Spec());
        List<String> ids = new ArrayList<>();
        for (int i = 0; i < 7; i++) {
            ids.add(sentMinutesAgo(i + 1, applied(approved("CREATOR", "Creator " + i), campaign)));
        }

        applicants(brand, campaign)
                .andExpect(jsonPath("$.items[*].application.id", contains(ids.subList(0, 5).toArray())))
                .andExpect(jsonPath("$.total").value(7))
                .andExpect(jsonPath("$.page").value(1))
                .andExpect(jsonPath("$.pageSize").value(5))
                .andExpect(jsonPath("$.pageCount").value(2));
        applicants(brand, campaign, "page", "2")
                .andExpect(jsonPath("$.items[*].application.id", contains(ids.subList(5, 7).toArray())))
                .andExpect(jsonPath("$.page").value(2));
        applicants(brand, campaign, "page", "9").andExpect(jsonPath("$.page").value(2));
        applicants(brand, campaign, "page", "0").andExpect(jsonPath("$.page").value(1));
        applicants(brand, campaign, "page", "2", "pageSize", "3")
                .andExpect(jsonPath("$.items[*].application.id", contains(ids.subList(3, 6).toArray())))
                .andExpect(jsonPath("$.pageCount").value(3));
        applicants(brand, campaign, "pageSize", "500").andExpect(jsonPath("$.pageSize").value(50));
    }

    @Test
    @DisplayName("FR-13: opening the list marks the campaign's applications as seen; one sent again is new again")
    void seen() throws Exception {
        Account brand = approved("BRAND", "Zain Cafe");
        Account other = approved("BRAND", "Other Cafe");
        Account creator = approved("CREATOR", "Ali Eats");
        String campaign = campaign(brand, new Spec());
        String elsewhere = campaign(brand, new Spec());
        String first = applied(creator, campaign);
        applied(approved("CREATOR", "Sara Travels"), campaign);
        applied(creator, elsewhere);

        applicants(other, campaign).andExpect(status().isNotFound());
        applicants(brand, campaign, "tab", "rejected")
                .andExpect(jsonPath("$.items", hasSize(0)))
                .andExpect(jsonPath("$.counts.newApplicants").value(2));
        applicants(brand, campaign)
                .andExpect(jsonPath("$.items[*].application.seenByBrand", contains(true, true)))
                .andExpect(jsonPath("$.counts.newApplicants").value(0));
        applicants(brand, elsewhere).andExpect(jsonPath("$.counts.newApplicants").value(1));

        withdraw(creator, first).andExpect(status().isOk());
        applied(creator, campaign);
        applicants(brand, campaign)
                .andExpect(jsonPath("$.items[0].application.id").value(first))
                .andExpect(jsonPath("$.items[0].application.seenByBrand").value(false))
                .andExpect(jsonPath("$.counts.newApplicants").value(1));
        applicants(brand, campaign).andExpect(jsonPath("$.counts.newApplicants").value(0));
    }

    @Test
    @DisplayName("FR-13: a creator suspended after applying stays listed without a card and is left out of a name search")
    void suspendedCreator() throws Exception {
        Account brand = approved("BRAND", "Zain Cafe");
        Account creator = approved("CREATOR", "Ali Eats");
        String campaign = campaign(brand, new Spec());
        String application = applied(creator, campaign);
        asSystem("update users set status = 'SUSPENDED' where id = ?::uuid", creator.id());

        applicants(brand, campaign)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].application.id").value(application))
                .andExpect(jsonPath("$.items[0].application.pitch").value("I film food every week."))
                .andExpect(jsonPath("$.items[0].creator").value(nullValue()))
                .andExpect(jsonPath("$.counts.applicants").value(1));
        applicants(brand, campaign, "text", "Ali").andExpect(jsonPath("$.items", hasSize(0)));
    }

    @Test
    @DisplayName("FR-03: another brand gets not found; the list is for brands only")
    void othersAreRefused() throws Exception {
        Account brand = approved("BRAND", "Zain Cafe");
        Account other = approved("BRAND", "Other Cafe");
        Account creator = approved("CREATOR", "Ali Eats");
        String campaign = campaign(brand, new Spec());
        applied(creator, campaign);

        refused(applicants(other, campaign), 404, "campaign_not_found");
        refused(applicants(brand, UUID.randomUUID().toString()), 404, "campaign_not_found");
        refused(applicants(brand, "not-an-id"), 404, "campaign_not_found");
        applicants(creator, campaign).andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/me/campaigns/" + campaign + "/applications").header(HttpHeaders.AUTHORIZATION, adminAuth()))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/me/campaigns/" + campaign + "/applications")).andExpect(status().isUnauthorized());
        applicants(brand, campaign).andExpect(jsonPath("$.counts.newApplicants").value(1));
    }

    @Test
    @DisplayName("FR-13, FR-03: the brand's campaign list and campaign page count its real applicants: in play, new, shortlisted, rejected")
    void countsOnTheCampaignListAndPage() throws Exception {
        Account brand = approved("BRAND", "Zain Cafe");
        Account other = approved("BRAND", "Other Cafe");
        Account creator = approved("CREATOR", "Ali Eats");
        String quiet = campaign(brand, new Spec());
        String busy = campaign(brand, new Spec());
        applied(creator, busy);
        inState("SHORTLISTED", applied(approved("CREATOR", "Sara Travels"), busy));
        inState("ACCEPTED", applied(approved("CREATOR", "Omar Cooks"), busy));
        inState("REJECTED", applied(approved("CREATOR", "Noor Bakes"), busy));
        inState("WITHDRAWN", applied(approved("CREATOR", "Huda Grills"), busy));
        applied(creator, campaign(other, new Spec()));

        mvc.perform(get("/api/v1/me/campaigns").header(HttpHeaders.AUTHORIZATION, brand.auth()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.rows[*].campaign.id", contains(busy, quiet)))
                .andExpect(jsonPath("$.rows[0].counts.applicants").value(3))
                .andExpect(jsonPath("$.rows[0].counts.newApplicants").value(2))
                .andExpect(jsonPath("$.rows[0].counts.shortlisted").value(1))
                .andExpect(jsonPath("$.rows[0].counts.rejected").value(1))
                .andExpect(jsonPath("$.rows[0].counts.newVerifiedApplicants").value(0))
                .andExpect(jsonPath("$.rows[0].counts.invited").value(0))
                .andExpect(jsonPath("$.rows[0].counts.deals").value(0))
                .andExpect(jsonPath("$.rows[0].counts.dealsInProgress").value(0))
                .andExpect(jsonPath("$.rows[1].counts.applicants").value(0))
                .andExpect(jsonPath("$.rows[1].counts.newApplicants").value(0));
        mvc.perform(get("/api/v1/me/campaigns").param("state", "open").header(HttpHeaders.AUTHORIZATION, brand.auth()))
                .andExpect(jsonPath("$.rows[0].counts.applicants").value(3));
        detail(brand, busy)
                .andExpect(jsonPath("$.counts.applicants").value(3))
                .andExpect(jsonPath("$.counts.newApplicants").value(2))
                .andExpect(jsonPath("$.counts.shortlisted").value(1))
                .andExpect(jsonPath("$.counts.rejected").value(1));
        mvc.perform(get("/api/v1/campaigns/" + busy).header(HttpHeaders.AUTHORIZATION, adminAuth()))
                .andExpect(jsonPath("$.counts.applicants").value(3));
        detail(creator, busy).andExpect(jsonPath("$.counts").value(nullValue()));

        applicants(brand, busy).andExpect(status().isOk());
        detail(brand, busy)
                .andExpect(jsonPath("$.counts.applicants").value(3))
                .andExpect(jsonPath("$.counts.newApplicants").value(0));
        mvc.perform(get("/api/v1/me/campaigns").header(HttpHeaders.AUTHORIZATION, other.auth()))
                .andExpect(jsonPath("$.rows[0].counts.applicants").value(1));
    }

    private String inState(String state, String applicationId) {
        asSystem("update applications set state = ? where id = ?::uuid", state, applicationId);
        return applicationId;
    }

    private String sentMinutesAgo(int minutes, String applicationId) {
        asSystem("update applications set applied_at = now() - make_interval(mins => ?) where id = ?::uuid", minutes, applicationId);
        return applicationId;
    }

    private static void refused(ResultActions result, int status, String code) throws Exception {
        result.andExpect(status().is(status)).andExpect(jsonPath("$.code").value(code));
    }

    private static void invalid(ResultActions result, String field) throws Exception {
        result.andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("validation_failed"))
                .andExpect(jsonPath("$.fields." + field).isNotEmpty());
    }
}
