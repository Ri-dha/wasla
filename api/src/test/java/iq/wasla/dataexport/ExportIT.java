package iq.wasla.dataexport;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;

import com.jayway.jsonpath.JsonPath;

import iq.wasla.AccountIntegrationTest;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.MvcResult;

/** THE-38 N-10, NFR-06: a user downloads their own data. */
class ExportIT extends AccountIntegrationTest {

    @Test
    @DisplayName("NFR-06, FR-03: the export is a JSON file with the user's own account, profile, campaigns, applications, deals, messages, notices and files, and nothing of anyone else")
    void exportHoldsOnlyTheCallersData() throws Exception {
        Account brand = approved("BRAND", "Zain Cafe");
        Account creator = approved("CREATOR", "Ali Eats");
        niches(creator, "food");
        asSystem("insert into rate_cards (creator_profile_id, platform, format, price) values (?::uuid, 'INSTAGRAM', 'REEL', 150000)",
                creatorProfileId(creator));
        Spec spec = new Spec();
        spec.title = "Eid box";
        String campaignId = campaign(brand, spec);
        String dealId = dealBetween(brand, creator, campaignId, 250_000);
        lock(brand, creator, dealId);
        sent(creator, dealId, "On it, filming tomorrow.");
        sent(brand, dealId, "Remember the logo.");
        String receipt = uploaded(brand, "PAYMENT_RECEIPT");
        markPaid(brand, payment(dealId, 1), "ZC-77", receipt).andExpect(status().isOk());
        setLocale(creator, "ckb").andExpect(status().isOk());

        Account otherBrand = approved("BRAND", "Other Brand");
        Account otherCreator = approved("CREATOR", "Sara Travels");
        Spec theirs = new Spec();
        theirs.title = "Somebody else's campaign";
        String otherDeal = dealBetween(otherBrand, otherCreator, campaign(otherBrand, theirs), 777_000);
        sent(otherCreator, otherDeal, "A stranger's message.");
        applied(otherCreator, campaignId, 333_000);

        MvcResult result = export(creator).andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CONTENT_TYPE, containsString("application/json")))
                .andExpect(header().string(HttpHeaders.CONTENT_DISPOSITION, containsString("attachment")))
                .andExpect(header().string(HttpHeaders.CONTENT_DISPOSITION, containsString("wasla-my-data.json")))
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, containsString("no-store")))
                .andReturn();
        String mine = result.getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);

        assertThat(JsonPath.<String>read(mine, "$.account.email")).isEqualTo(emailOf(creator));
        assertThat(JsonPath.<String>read(mine, "$.account.role")).isEqualTo("CREATOR");
        assertThat(JsonPath.<String>read(mine, "$.settings.language")).isEqualTo("ckb");
        assertThat(JsonPath.<String>read(mine, "$.creatorProfile.displayName")).isEqualTo("Ali Eats");
        assertThat(JsonPath.<List<String>>read(mine, "$.creatorProfile.nicheIds")).containsExactly("food");
        assertThat(JsonPath.<Object>read(mine, "$.brandProfile")).isNull();
        assertThat(JsonPath.<Integer>read(mine, "$.rateCard[0].price")).isEqualTo(150_000);
        assertThat(JsonPath.<List<Object>>read(mine, "$.documents")).hasSize(1);
        assertThat(JsonPath.<List<Object>>read(mine, "$.campaigns")).isEmpty();
        assertThat(JsonPath.<List<String>>read(mine, "$.applications[*].campaignTitle")).containsExactly("Eid box");
        assertThat(JsonPath.<List<String>>read(mine, "$.deals[*].id")).containsExactly(dealId);
        assertThat(JsonPath.<String>read(mine, "$.deals[0].mySide")).isEqualTo("creator");
        assertThat(JsonPath.<String>read(mine, "$.deals[0].otherSide")).isEqualTo("Zain Cafe");
        assertThat(JsonPath.<List<Object>>read(mine, "$.deals[0].terms")).hasSize(1);
        assertThat(JsonPath.<List<Object>>read(mine, "$.deals[0].deliverables")).hasSize(1);
        assertThat(JsonPath.<List<String>>read(mine, "$.deals[0].payments[*].state")).containsExactly("marked_paid", "pending");
        assertThat(JsonPath.<String>read(mine, "$.deals[0].payments[0].receipt")).isEqualTo("shot.png");
        assertThat(JsonPath.<List<String>>read(mine, "$.messages[*].body")).containsExactly("On it, filming tomorrow.");
        assertThat(JsonPath.<List<String>>read(mine, "$.notifications[*].kind")).contains("application_accepted", "payment_marked_paid");
        assertThat(JsonPath.<List<String>>read(mine, "$.files[*].purpose")).containsExactly("account_document");
        // The brand's message reaches this file only as the notice the creator was sent about it.
        assertThat(JsonPath.<List<String>>read(mine, "$.notifications[?(@.kind == 'message_received')].facts.detail"))
                .containsExactly("Remember the logo.");
        assertThat(mine).doesNotContain("A stranger's message.")
                .doesNotContain("Somebody else's campaign").doesNotContain("Sara Travels").doesNotContain("777000")
                .doesNotContain("333000").doesNotContain(emailOf(brand)).doesNotContain(emailOf(otherCreator))
                .doesNotContain("passwordHash").doesNotContain("password_hash").doesNotContain("token").doesNotContain("Token").doesNotContain("{bcrypt}").doesNotContain("object_key")
                .doesNotContain("objectKey");

        String theirsToo = export(brand).andExpect(status().isOk()).andReturn().getResponse()
                .getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
        assertThat(JsonPath.<String>read(theirsToo, "$.brandProfile.name")).isEqualTo("Zain Cafe");
        assertThat(JsonPath.<Object>read(theirsToo, "$.creatorProfile")).isNull();
        assertThat(JsonPath.<List<String>>read(theirsToo, "$.campaigns[*].title")).containsExactly("Eid box");
        assertThat(JsonPath.<List<String>>read(theirsToo, "$.campaigns[0].nicheIds")).containsExactly("food");
        assertThat(JsonPath.<String>read(theirsToo, "$.deals[0].mySide")).isEqualTo("brand");
        assertThat(JsonPath.<String>read(theirsToo, "$.deals[0].otherSide")).isEqualTo("Ali Eats");
        assertThat(JsonPath.<List<String>>read(theirsToo, "$.messages[*].body")).containsExactly("Remember the logo.");
        assertThat(JsonPath.<List<String>>read(theirsToo, "$.files[*].purpose"))
                .containsExactlyInAnyOrder("account_document", "payment_receipt");
        // Another creator's pitch and price on the brand's campaign are theirs, not the brand's.
        assertThat(JsonPath.<List<Object>>read(theirsToo, "$.applications")).isEmpty();
        assertThat(theirsToo).doesNotContain("333000")
                .doesNotContain(emailOf(creator)).doesNotContain("Somebody else's campaign");
    }

    @Test
    @DisplayName("NFR-06, RP-08: a creator's export carries the latest numbers of each of their posts, or why there are none; a brand's carries none")
    void exportCarriesTheCreatorsPostNumbers() throws Exception {
        Account brand = approved("BRAND", "Zain Cafe");
        Account creator = approved("CREATOR", "Ali Eats");
        String dealId = activeDeal(brand, creator);
        deliver(brand, creator, dealId);
        String post = deliverable(dealId, 1);

        String unread = export(creator).andExpect(status().isOk()).andReturn().getResponse()
                .getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
        assertThat(JsonPath.<List<String>>read(unread, "$.postNumbers[*].notAvailable")).containsExactly("no_account");
        assertThat(JsonPath.<List<Object>>read(unread, "$.postNumbers[*].views")).containsOnlyNulls();

        asSystem("delete from post_stats where deliverable_id = ?::uuid", post);
        for (int day = 1; day <= 2; day++) {
            asSystem("insert into post_stats (deliverable_id, day, views, likes, comments, posted_at, read_at)"
                    + " values (?::uuid, current_date + ?, ?, 90, 12, now(), now())", post, day, 1_000 * day);
        }
        String mine = export(creator).andExpect(status().isOk()).andReturn().getResponse()
                .getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
        assertThat(JsonPath.<List<Object>>read(mine, "$.postNumbers")).hasSize(1);
        assertThat(JsonPath.<String>read(mine, "$.postNumbers[0].dealId")).isEqualTo(dealId);
        assertThat(JsonPath.<String>read(mine, "$.postNumbers[0].postUrl")).isEqualTo(REEL_LINK);
        assertThat(JsonPath.<String>read(mine, "$.postNumbers[0].platform")).isEqualTo("instagram");
        assertThat(JsonPath.<Integer>read(mine, "$.postNumbers[0].views")).isEqualTo(2_000);
        assertThat(JsonPath.<Integer>read(mine, "$.postNumbers[0].likes")).isEqualTo(90);
        assertThat(JsonPath.<Integer>read(mine, "$.postNumbers[0].comments")).isEqualTo(12);
        assertThat(JsonPath.<String>read(mine, "$.postNumbers[0].readAt")).isNotBlank();
        assertThat(JsonPath.<Object>read(mine, "$.postNumbers[0].notAvailable")).isNull();

        String theirs = export(brand).andExpect(status().isOk()).andReturn().getResponse()
                .getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
        assertThat(JsonPath.<List<Object>>read(theirs, "$.postNumbers")).isEmpty();
    }

    @Test
    @DisplayName("NFR-05, NFR-06: the export is limited to 3 an hour per user and needs a signed-in user")
    void exportIsRateLimited() throws Exception {
        Account brand = signUp("BRAND", "Zain Cafe");
        Account other = signUp("BRAND", "Other Brand");

        for (int i = 0; i < 3; i++) {
            export(brand).andExpect(status().isOk());
        }
        refused(export(brand), 429, "rate_limited");
        export(other).andExpect(status().isOk());
        mvc.perform(get("/api/v1/me/export")).andExpect(status().isUnauthorized());
    }
}
