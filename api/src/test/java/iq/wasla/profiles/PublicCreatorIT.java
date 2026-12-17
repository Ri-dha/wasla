package iq.wasla.profiles;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

/** PRD A6, FR-03, FR-05: the public creator profile by handle and its on/off switch. */
class PublicCreatorIT extends CreatorIntegrationTest {

    private static final String LINK = "/api/v1/me/creator-profile/public-link";

    @Test
    @DisplayName("PRD A6: an approved creator's public profile answers without a token, with photo and rate card, and no email")
    void approvedProfileIsPublic() throws Exception {
        Account creator = approved("CREATOR", "Public Sara");
        String photoId = upload(creator, "AVATAR");
        mvc.perform(put("/api/v1/me/creator-profile").header(HttpHeaders.AUTHORIZATION, creator.auth())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(CreatorProfileIT.body("Public Sara", photoId, "Fashion", "[\"fashion\"]", "erbil", "[\"en\"]")))
                .andExpect(status().isOk());
        mvc.perform(post("/api/v1/me/rate-cards").header(HttpHeaders.AUTHORIZATION, creator.auth())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"platform\":\"instagram\",\"format\":\"reel\",\"price\":250000}"))
                .andExpect(status().isCreated());
        String handle = handleOf(creator);

        String json = mvc.perform(get("/api/v1/public/creators/" + handle))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.profile.id").value(profileIdOf(creator)))
                .andExpect(jsonPath("$.profile.userId").value(creator.id()))
                .andExpect(jsonPath("$.profile.displayName").value("Public Sara"))
                .andExpect(jsonPath("$.profile.publicHandle").value(handle))
                .andExpect(jsonPath("$.profile.photo.url").value("/api/v1/public/files/" + photoId))
                .andExpect(jsonPath("$.profile.nicheIds", contains("fashion")))
                .andExpect(jsonPath("$.rateCards[0].price").value(250000))
                .andExpect(jsonPath("$.accounts", empty()))
                .andExpect(jsonPath("$.verified").value(false))
                .andExpect(jsonPath("$.viewer").value(nullValue()))
                .andReturn().getResponse().getContentAsString();

        assertThat(json).doesNotContain(creator.email()).doesNotContain("@").doesNotContainIgnoringCase("email")
                .doesNotContain("reviewStatus").doesNotContain("\"status\"");
        mvc.perform(get("/api/v1/public/files/" + photoId)).andExpect(status().isOk());
    }

    @Test
    @DisplayName("PRD A6, FR-03: pending, rejected and suspended accounts answer 404, the same as an unknown handle")
    void unapprovedAndSuspendedAccountsAreNotPublic() throws Exception {
        Account creator = signUp("CREATOR", "Hidden Ali");
        String path = "/api/v1/public/creators/" + handleOf(creator);

        notFound(path);
        review(creator, "REJECTED");
        notFound(path);
        review(creator, "APPROVED");
        mvc.perform(get(path)).andExpect(status().isOk());
        setStatus(creator, "SUSPENDED");
        notFound(path);
        setStatus(creator, "ACTIVE");
        mvc.perform(get(path)).andExpect(status().isOk());

        notFound("/api/v1/public/creators/no-such-handle-anywhere");
        notFound("/api/v1/public/creators/not_a.handle");
        notFound(path.toUpperCase().replace("/API/V1/PUBLIC/CREATORS/", "/api/v1/public/creators/"));
    }

    @Test
    @DisplayName("PRD A6: the link is on by default; the creator switches it off and on, and nobody else can")
    void creatorSwitchesTheLinkOffAndOn() throws Exception {
        Account creator = approved("CREATOR", "Switch");
        Account brand = approved("BRAND", "Brand");
        String path = "/api/v1/public/creators/" + handleOf(creator);
        mvc.perform(get(path)).andExpect(status().isOk());

        setLink(creator, "{\"enabled\":false}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.profile.publicProfileEnabled").value(false))
                .andExpect(jsonPath("$.profile.userId").value(creator.id()));
        notFound(path);
        // Inside the app a signed-in brand still sees the approved creator.
        mvc.perform(get("/api/v1/creators/" + profileIdOf(creator)).header(HttpHeaders.AUTHORIZATION, brand.auth()))
                .andExpect(status().isOk());

        setLink(creator, "{\"enabled\":true}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.profile.publicProfileEnabled").value(true));
        mvc.perform(get(path)).andExpect(status().isOk());

        setLink(creator, "{}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("validation_failed"))
                .andExpect(jsonPath("$.fields.enabled").exists());
        setLink(brand, "{\"enabled\":false}").andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("profile_not_found"));
        mvc.perform(put(LINK).contentType(MediaType.APPLICATION_JSON).content("{\"enabled\":false}"))
                .andExpect(status().isUnauthorized());
        mvc.perform(get(path)).andExpect(status().isOk());
    }

    private void notFound(String path) throws Exception {
        mvc.perform(get(path))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("profile_not_found"));
    }

    private ResultActions setLink(Account account, String body) throws Exception {
        return mvc.perform(put(LINK).header(HttpHeaders.AUTHORIZATION, account.auth())
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }
}
