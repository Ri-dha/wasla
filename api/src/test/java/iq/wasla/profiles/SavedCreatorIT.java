package iq.wasla.profiles;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.empty;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.ResultActions;

/** PRD S3, FR-03, FR-16: a brand saves creators, takes them off and lists them (THE-17 S-03). */
class SavedCreatorIT extends CreatorIntegrationTest {

    private static final String SAVED = "/api/v1/me/saved-creators";

    @BeforeEach
    void hideCreatorsOfOtherTests() {
        asSystem("update users set status = 'SUSPENDED' where role = 'CREATOR' and status = 'ACTIVE'");
    }

    @Test
    @DisplayName("PRD S3: a brand still in review saves two creators, sees them newest saved first, and takes one off; both moves can be repeated")
    void saveListAndUnsave() throws Exception {
        Account brand = signUp("BRAND", "Zain Cafe");
        String ali = profileIdOf(approved("CREATOR", "Ali Eats"));
        String sara = profileIdOf(approved("CREATOR", "Sara Styles"));

        saved(brand).andExpect(status().isOk()).andExpect(jsonPath("$", empty()));
        save(brand, ali).andExpect(status().isNoContent());
        save(brand, ali).andExpect(status().isNoContent());
        asSystem("delete from saved_creators where creator_profile_id = ?::uuid", ali);
        asSystem("""
                insert into saved_creators (brand_profile_id, creator_profile_id, created_at)
                select id, ?::uuid, now() - interval '1 hour' from brand_profiles where user_id = ?::uuid
                """, ali, brand.id());
        save(brand, sara).andExpect(status().isNoContent());

        saved(brand)
                .andExpect(jsonPath("$[*].id", contains(sara, ali)))
                .andExpect(jsonPath("$[0].displayName").value("Sara Styles"))
                .andExpect(jsonPath("$[0].saved").value(true));

        unsave(brand, sara).andExpect(status().isNoContent());
        unsave(brand, sara).andExpect(status().isNoContent());
        unsave(brand, UUID.randomUUID().toString()).andExpect(status().isNoContent());
        saved(brand).andExpect(jsonPath("$[*].id", contains(ali)));
    }

    @Test
    @DisplayName("FR-15, PRD S3: search and a creator's page say whether the calling brand saved the creator; saved=true keeps only those")
    void savedFlagOnSearchAndProfile() throws Exception {
        Account brand = approved("BRAND", "Zain Cafe");
        Account otherBrand = approved("BRAND", "Noor Mall");
        String ali = profileIdOf(approved("CREATOR", "Ali Eats"));
        String sara = profileIdOf(approved("CREATOR", "Sara Styles"));
        save(brand, ali).andExpect(status().isNoContent());
        save(otherBrand, sara).andExpect(status().isNoContent());

        search(brand.auth())
                .andExpect(jsonPath("$.items[*].id", contains(sara, ali)))
                .andExpect(jsonPath("$.items[*].saved", contains(false, true)));
        search(brand.auth(), "saved", "true").andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[*].id", contains(ali)));
        search(otherBrand.auth(), "saved", "true").andExpect(jsonPath("$.items[*].id", contains(sara)));
        search(brand.auth(), "saved", "true", "text", "sara").andExpect(jsonPath("$.items", empty()));
        search(adminAuth(), "saved", "true").andExpect(jsonPath("$.items", empty()));
        search(adminAuth()).andExpect(jsonPath("$.items[*].saved", contains(false, false)));

        profile(brand, ali).andExpect(jsonPath("$.viewer.saved").value(true));
        profile(brand, sara).andExpect(jsonPath("$.viewer.saved").value(false));
        profile(otherBrand, ali).andExpect(jsonPath("$.viewer.saved").value(false));
    }

    @Test
    @DisplayName("FR-16, FR-03: only a visible creator can be saved; a saved creator who is suspended leaves the list and returns when the suspension is lifted")
    void onlyVisibleCreators() throws Exception {
        Account brand = approved("BRAND", "Zain Cafe");
        Account creator = approved("CREATOR", "Ali Eats");
        Account pending = signUp("CREATOR", "Omar Cooks");
        String creatorId = profileIdOf(creator);

        for (String unknown : new String[] {profileIdOf(pending), UUID.randomUUID().toString(), "not-an-id"}) {
            save(brand, unknown).andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("profile_not_found"));
        }
        save(brand, creatorId).andExpect(status().isNoContent());

        setStatus(creator, "SUSPENDED");
        saved(brand).andExpect(jsonPath("$", empty()));
        search(brand.auth(), "saved", "true").andExpect(jsonPath("$.items", empty()));
        setStatus(creator, "ACTIVE");
        saved(brand).andExpect(jsonPath("$[*].id", contains(creatorId)));
    }

    @Test
    @DisplayName("FR-03: only brands have a saved list: a creator and an admin get 403, a visitor 401")
    void brandsOnly() throws Exception {
        Account creator = approved("CREATOR", "Ali Eats");
        String creatorId = profileIdOf(creator);

        for (String auth : new String[] {creator.auth(), adminAuth()}) {
            mvc.perform(get(SAVED).header(HttpHeaders.AUTHORIZATION, auth)).andExpect(status().isForbidden());
            mvc.perform(put(SAVED + "/" + creatorId).header(HttpHeaders.AUTHORIZATION, auth)).andExpect(status().isForbidden());
            mvc.perform(delete(SAVED + "/" + creatorId).header(HttpHeaders.AUTHORIZATION, auth)).andExpect(status().isForbidden());
        }
        mvc.perform(get(SAVED)).andExpect(status().isUnauthorized());
        mvc.perform(put(SAVED + "/" + creatorId)).andExpect(status().isUnauthorized());
    }

    private ResultActions save(Account brand, String creatorId) throws Exception {
        return mvc.perform(put(SAVED + "/" + creatorId).header(HttpHeaders.AUTHORIZATION, brand.auth()));
    }

    private ResultActions unsave(Account brand, String creatorId) throws Exception {
        return mvc.perform(delete(SAVED + "/" + creatorId).header(HttpHeaders.AUTHORIZATION, brand.auth()));
    }

    private ResultActions saved(Account brand) throws Exception {
        return mvc.perform(get(SAVED).header(HttpHeaders.AUTHORIZATION, brand.auth()));
    }

    private ResultActions profile(Account brand, String creatorId) throws Exception {
        return mvc.perform(get("/api/v1/creators/" + creatorId).header(HttpHeaders.AUTHORIZATION, brand.auth()));
    }

    private ResultActions search(String auth, String... query) throws Exception {
        var request = get("/api/v1/creators").header(HttpHeaders.AUTHORIZATION, auth);
        for (int i = 0; i < query.length; i += 2) {
            request.param(query[i], query[i + 1]);
        }
        return mvc.perform(request);
    }
}
