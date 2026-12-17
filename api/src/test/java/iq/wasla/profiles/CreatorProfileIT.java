package iq.wasla.profiles;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

/** FR-05, FR-03, PRD A4: the creator profile endpoints, end to end. */
class CreatorProfileIT extends CreatorIntegrationTest {

    private static final String ME = "/api/v1/me/creator-profile";

    @Test
    @DisplayName("FR-05: sign-up creates the creator's profile with a handle from the name; a brand gets none")
    void signUpCreatesTheProfile() throws Exception {
        String name = "Ali Eats " + UUID.randomUUID().toString().substring(0, 8);
        Account creator = signUp("CREATOR", name);
        Account brand = signUp("BRAND", "Noor");

        mvc.perform(get(ME).header(HttpHeaders.AUTHORIZATION, creator.auth()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.profile.userId").value(creator.id()))
                .andExpect(jsonPath("$.profile.displayName").value(name))
                .andExpect(jsonPath("$.profile.personName").value(nullValue()))
                .andExpect(jsonPath("$.profile.photo").value(nullValue()))
                .andExpect(jsonPath("$.profile.bio").value(""))
                .andExpect(jsonPath("$.profile.nicheIds", empty()))
                .andExpect(jsonPath("$.profile.languageIds", empty()))
                .andExpect(jsonPath("$.profile.country").value("IQ"))
                .andExpect(jsonPath("$.profile.cityId").value(nullValue()))
                .andExpect(jsonPath("$.profile.publicHandle").value(name.toLowerCase().replace(' ', '-')))
                .andExpect(jsonPath("$.profile.publicProfileEnabled").value(true))
                .andExpect(jsonPath("$.accounts", empty()))
                .andExpect(jsonPath("$.rateCards", empty()))
                .andExpect(jsonPath("$.verified").value(false))
                .andExpect(jsonPath("$.completeness.percent").value(0))
                .andExpect(jsonPath("$.completeness.missing", contains("photo", "bio", "niches", "account", "rate_card")))
                .andExpect(jsonPath("$.completeness.platformsWithoutRate", contains("instagram", "tiktok", "youtube")))
                .andExpect(jsonPath("$.viewer").value(nullValue()));

        mvc.perform(get(ME).header(HttpHeaders.AUTHORIZATION, brand.auth()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("profile_not_found"));
        mvc.perform(get(ME)).andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("FR-05: handles are slugs; a name with no Latin letters is 'creator'; clashes and reserved words get a number")
    void handlesAreGeneratedOnce() throws Exception {
        String unique = "Zed" + UUID.randomUUID().toString().replace("-", "").substring(0, 10);
        assertThat(handleOf(signUp("CREATOR", "  " + unique + " & Co.  "))).isEqualTo(unique.toLowerCase() + "-co");
        assertThat(handleOf(signUp("CREATOR", unique + " & Co"))).isEqualTo(unique.toLowerCase() + "-co-2");
        assertThat(handleOf(signUp("CREATOR", unique + " -- co"))).isEqualTo(unique.toLowerCase() + "-co-3");
        assertThat(handleOf(signUp("CREATOR", "علي كريم"))).matches("creator(-\\d+)?");
        assertThat(handleOf(signUp("CREATOR", "Admin"))).matches("admin-\\d+");
        assertThat(handleOf(signUp("CREATOR", "Al"))).matches("creator-al(-\\d+)?");
        assertThat(handleOf(signUp("CREATOR", "x".repeat(100)))).matches("x{32}(-\\d+)?");
    }

    @Test
    @DisplayName("FR-05: the creator saves name, photo, bio, niches, city and languages; the handle and the account's name follow the rules")
    void creatorSavesTheProfile() throws Exception {
        Account creator = signUp("CREATOR", "Sara Styles");
        String handle = handleOf(creator);
        String photoId = upload(creator, "AVATAR");

        save(creator, body("  Sara S.  ", photoId, "  Fashion in Erbil  ", "[\"fashion\",\"beauty\",\"lifestyle\"]", "erbil",
                "[\"en\",\"ckb\",\"en\"]"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.profile.displayName").value("Sara S."))
                .andExpect(jsonPath("$.profile.photo.id").value(photoId))
                .andExpect(jsonPath("$.profile.photo.url").value("/api/v1/public/files/" + photoId))
                .andExpect(jsonPath("$.profile.bio").value("Fashion in Erbil"))
                .andExpect(jsonPath("$.profile.nicheIds", contains("fashion", "beauty", "lifestyle")))
                .andExpect(jsonPath("$.profile.cityId").value("erbil"))
                .andExpect(jsonPath("$.profile.languageIds", contains("ckb", "en")))
                .andExpect(jsonPath("$.profile.publicHandle").value(handle))
                .andExpect(jsonPath("$.completeness.percent").value(60))
                .andExpect(jsonPath("$.completeness.missing", contains("account", "rate_card")));

        mvc.perform(get("/api/v1/me").header(HttpHeaders.AUTHORIZATION, creator.auth()))
                .andExpect(jsonPath("$.displayName").value("Sara S."));

        // The order of the niches is kept when it changes; clearing the optional fields works.
        save(creator, body("Sara S.", null, "", "[\"lifestyle\",\"fashion\"]", null, "[\"ar\"]"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.profile.photo").value(nullValue()))
                .andExpect(jsonPath("$.profile.bio").value(""))
                .andExpect(jsonPath("$.profile.nicheIds", contains("lifestyle", "fashion")))
                .andExpect(jsonPath("$.profile.cityId").value(nullValue()))
                .andExpect(jsonPath("$.profile.languageIds", contains("ar")));
        mvc.perform(get(ME).header(HttpHeaders.AUTHORIZATION, creator.auth()))
                .andExpect(jsonPath("$.profile.nicheIds", contains("lifestyle", "fashion")))
                .andExpect(jsonPath("$.profile.publicHandle").value(handle));
    }

    @Test
    @DisplayName("FR-05: 1 to 3 different niches, a name, a language and known reference ids are required, each named by its field")
    void invalidProfilesAreRefusedByField() throws Exception {
        Account creator = signUp("CREATOR", "Checks");
        String niches = "[\"food\"]";
        String languages = "[\"ar\"]";

        refused(creator, body(" ", null, "", niches, "baghdad", languages), "displayName");
        refused(creator, body("x".repeat(121), null, "", niches, "baghdad", languages), "displayName");
        refused(creator, body("Checks", null, "b".repeat(601), niches, "baghdad", languages), "bio");
        refused(creator, body("Checks", null, "", "[]", "baghdad", languages), "nicheIds");
        refused(creator, body("Checks", null, "", "[\"food\",\"tech\",\"travel\",\"music\"]", "baghdad", languages), "nicheIds");
        refused(creator, body("Checks", null, "", "[\"food\",\"food\"]", "baghdad", languages), "nicheIds");
        refused(creator, body("Checks", null, "", "[\"astrology\"]", "baghdad", languages), "nicheIds");
        refused(creator, body("Checks", null, "", "[null]", "baghdad", languages), "nicheIds");
        refused(creator, body("Checks", null, "", niches, "atlantis", languages), "cityId");
        refused(creator, body("Checks", null, "", niches, "baghdad", "[]"), "languageIds");
        refused(creator, body("Checks", null, "", niches, "baghdad", "[\"fr\"]"), "languageIds");
        refused(creator, body("Checks", null, "", niches, "baghdad", languages).replace("\"IQ\"", "\"US\""), "country");
        mvc.perform(put(ME).header(HttpHeaders.AUTHORIZATION, creator.auth()).contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("validation_failed"));

        mvc.perform(get(ME).header(HttpHeaders.AUTHORIZATION, creator.auth()))
                .andExpect(jsonPath("$.profile.nicheIds", empty()));
    }

    @Test
    @DisplayName("FR-03: someone else's file, a file with another purpose and an unknown id cannot become the photo")
    void photoMustBeTheCreatorsOwnAvatar() throws Exception {
        Account creator = signUp("CREATOR", "Photo");
        Account other = signUp("CREATOR", "Other");

        for (String fileId : new String[] {upload(other, "AVATAR"), upload(creator, "LOGO"), UUID.randomUUID().toString(),
                "not-an-id"}) {
            save(creator, body("Photo", fileId, "", "[\"food\"]", "baghdad", "[\"ar\"]"))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("file_not_allowed"));
        }
        mvc.perform(get(ME).header(HttpHeaders.AUTHORIZATION, creator.auth()))
                .andExpect(jsonPath("$.profile.photo").value(nullValue()));
    }

    @Test
    @DisplayName("FR-03, PRD A4: until the account is approved, and while it is suspended, only the creator and admins see the profile")
    void profileIsVisibleToOthersOnlyWhileApprovedAndActive() throws Exception {
        Account creator = signUp("CREATOR", "Visible");
        Account brand = approved("BRAND", "Brand");
        Account otherCreator = approved("CREATOR", "Peer");
        String admin = adminAuth();
        String path = "/api/v1/creators/" + profileIdOf(creator);
        String photoId = upload(creator, "AVATAR");
        save(creator, body("Visible", photoId, "Hello", "[\"food\"]", "baghdad", "[\"ar\"]")).andExpect(status().isOk());

        mvc.perform(get(path)).andExpect(status().isUnauthorized());
        for (String reviewStatus : new String[] {"PENDING", "REJECTED"}) {
            review(creator, reviewStatus);
            notFound(path, brand.auth());
            notFound(path, otherCreator.auth());
            mvc.perform(get(path).header(HttpHeaders.AUTHORIZATION, creator.auth())).andExpect(status().isOk());
            mvc.perform(get(path).header(HttpHeaders.AUTHORIZATION, admin)).andExpect(status().isOk());
        }

        review(creator, "APPROVED");
        mvc.perform(get(path).header(HttpHeaders.AUTHORIZATION, brand.auth()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.profile.displayName").value("Visible"))
                .andExpect(jsonPath("$.profile.photo.id").value(photoId))
                .andExpect(jsonPath("$.profile.nicheIds", contains("food")))
                .andExpect(jsonPath("$.viewer.saved").value(false))
                .andExpect(jsonPath("$.viewer.invitedCampaignIds", empty()))
                .andExpect(jsonPath("$.viewer.unavailableCampaignIds", empty()));
        mvc.perform(get(path).header(HttpHeaders.AUTHORIZATION, otherCreator.auth()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.viewer").value(nullValue()));

        setStatus(creator, "SUSPENDED");
        notFound(path, brand.auth());
        notFound(path, otherCreator.auth());
        mvc.perform(get(path).header(HttpHeaders.AUTHORIZATION, creator.auth())).andExpect(status().isOk());
        mvc.perform(get(path).header(HttpHeaders.AUTHORIZATION, admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.viewer").value(nullValue()));

        notFound("/api/v1/creators/" + UUID.randomUUID(), brand.auth());
        notFound("/api/v1/creators/not-an-id", brand.auth());
    }

    private void notFound(String path, String auth) throws Exception {
        mvc.perform(get(path).header(HttpHeaders.AUTHORIZATION, auth))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("profile_not_found"));
    }

    private void refused(Account creator, String body, String field) throws Exception {
        save(creator, body)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("validation_failed"))
                .andExpect(jsonPath("$.fields." + field).exists());
    }

    private ResultActions save(Account creator, String body) throws Exception {
        return mvc.perform(put(ME).header(HttpHeaders.AUTHORIZATION, creator.auth())
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    static String body(String name, String photoFileId, String bio, String nicheIds, String cityId, String languageIds) {
        return """
                {"displayName":"%s","photoFileId":%s,"bio":"%s","nicheIds":%s,"country":"IQ","cityId":%s,"languageIds":%s}
                """.formatted(name, quoted(photoFileId), bio, nicheIds, quoted(cityId), languageIds);
    }

    private static String quoted(String value) {
        return value == null ? "null" : "\"" + value + "\"";
    }
}
