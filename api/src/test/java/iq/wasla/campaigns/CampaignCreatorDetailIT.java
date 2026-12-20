package iq.wasla.campaigns;

import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;

/** PRD C3, C4, FR-02, FR-03, FR-11, FR-12: one campaign as a creator sees it (AP-03). */
class CampaignCreatorDetailIT extends CampaignsIntegrationTest {

    @Test
    @DisplayName("PRD C4: a creator who may apply sees the campaign, its brand, themselves as Unverified and nothing blocking")
    void creatorWhoMayApply() throws Exception {
        Account brand = approved("BRAND", "Zain Cafe");
        Account creator = approved("CREATOR", "Ali Eats");
        Spec spec = new Spec();
        spec.followerMin = 50_000;
        String id = campaign(brand, spec);

        detail(creator, id)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.campaign.id").value(id))
                .andExpect(jsonPath("$.campaign.followerMin").value(50000))
                .andExpect(jsonPath("$.brand.id").value(brandProfileId(brand)))
                .andExpect(jsonPath("$.brand.name").value("Zain Cafe"))
                .andExpect(jsonPath("$.counts").value(nullValue()))
                .andExpect(jsonPath("$.myApplication").value(nullValue()))
                .andExpect(jsonPath("$.eligible").value(true))
                .andExpect(jsonPath("$.closesInDays").value(10))
                .andExpect(jsonPath("$.applyAs.creator.id").value(creatorProfileId(creator)))
                .andExpect(jsonPath("$.applyAs.creator.userId").value(creator.id()))
                .andExpect(jsonPath("$.applyAs.creator.displayName").value("Ali Eats"))
                .andExpect(jsonPath("$.applyAs.creator.photo").value(nullValue()))
                .andExpect(jsonPath("$.applyAs.creator.cityId").value(""))
                .andExpect(jsonPath("$.applyAs.creator.nicheIds", hasSize(0)))
                .andExpect(jsonPath("$.applyAs.creator.verified").value(false))
                .andExpect(jsonPath("$.applyAs.stats", hasSize(0)))
                .andExpect(jsonPath("$.applyAs.suggestedRate").value(nullValue()))
                .andExpect(jsonPath("$.applyAs.blockedBy").value(nullValue()));
    }

    @Test
    @DisplayName("PRD C4: the suggested price is the creator's lowest rate whose platform and format both match the campaign")
    void suggestedRate() throws Exception {
        Account brand = approved("BRAND", "Zain Cafe");
        Account creator = approved("CREATOR", "Ali Eats");
        Spec spec = new Spec();
        spec.platforms = List.of("INSTAGRAM", "TIKTOK");
        spec.types = List.of("REEL", "VIDEO");
        String id = campaign(brand, spec);

        rate(creator, "instagram", "post", 50_000);
        rate(creator, "youtube", "video", 60_000);
        detail(creator, id).andExpect(jsonPath("$.applyAs.suggestedRate").value(nullValue()));

        rate(creator, "instagram", "reel", 300_000);
        rate(creator, "tiktok", "video", 180_000);
        detail(creator, id)
                .andExpect(jsonPath("$.applyAs.suggestedRate.platform").value("tiktok"))
                .andExpect(jsonPath("$.applyAs.suggestedRate.format").value("video"))
                .andExpect(jsonPath("$.applyAs.suggestedRate.price").value(180000));
    }

    @Test
    @DisplayName("FR-02, FR-11, FR-12: blockedBy names what applying would be refused with, in the order the checks run")
    void blockedBy() throws Exception {
        Account brand = approved("BRAND", "Zain Cafe");
        Account creator = signUp("CREATOR", "Ali Eats");
        Spec spec = new Spec();
        spec.deadline = LocalDate.parse("2027-03-20");
        String id = campaign(brand, spec);
        TestClock.setBaghdad("2027-03-21T00:01:00");

        blocked(creator, id, "email_unverified");
        asSystem("update users set email_verified_at = now() where id = ?::uuid", creator.id());
        blocked(creator, id, "review_pending");
        asSystem("update users set review_status = 'REJECTED' where id = ?::uuid", creator.id());
        blocked(creator, id, "review_rejected");
        asSystem("update users set review_status = 'APPROVED' where id = ?::uuid", creator.id());
        blocked(creator, id, "deadline_passed");

        TestClock.setBaghdad("2027-03-20T23:59:00");
        detail(creator, id).andExpect(jsonPath("$.applyAs.blockedBy").value(nullValue()))
                .andExpect(jsonPath("$.closesInDays").value(0));

        String application = applied(creator, id);
        blocked(creator, id, "already_applied");
        detail(creator, id)
                .andExpect(jsonPath("$.myApplication.id").value(application))
                .andExpect(jsonPath("$.myApplication.campaignId").value(id))
                .andExpect(jsonPath("$.myApplication.creatorId").value(creatorProfileId(creator)))
                .andExpect(jsonPath("$.myApplication.state").value("applied"))
                .andExpect(jsonPath("$.myApplication.origin").value("application"))
                .andExpect(jsonPath("$.myApplication.pitch").value("I film food every week."))
                .andExpect(jsonPath("$.myApplication.proposedPrice").value(250000))
                .andExpect(jsonPath("$.myApplication.createdAt").isNotEmpty())
                .andExpect(jsonPath("$.myApplication.decidedAt").value(nullValue()))
                .andExpect(jsonPath("$.myApplication.seenByBrand").value(false))
                .andExpect(jsonPath("$.myApplication.dealId").value(nullValue()));

        withdraw(creator, application).andExpect(status().isOk());
        detail(creator, id).andExpect(jsonPath("$.applyAs.blockedBy").value(nullValue()))
                .andExpect(jsonPath("$.myApplication.state").value("withdrawn"));

        asSystem("update campaigns set state = 'CLOSED', closed_at = now() where id = ?::uuid", id);
        blocked(creator, id, "invalid_state");
        TestClock.setBaghdad("2027-03-21T00:01:00");
        blocked(creator, id, "invalid_state");
    }

    @Test
    @DisplayName("FR-03: a creator reads a campaign that is open and visible, or one they applied to; anything else is not found")
    void whatACreatorMaySee() throws Exception {
        Account brand = approved("BRAND", "Zain Cafe");
        Account creator = approved("CREATOR", "Ali Eats");
        Account stranger = approved("CREATOR", "Sara Travels");
        Spec draftSpec = new Spec();
        draftSpec.state = "DRAFT";
        String draft = campaign(brand, draftSpec);
        String open = campaign(brand, new Spec());
        applied(creator, open);

        notFound(creator, draft);
        asSystem("update campaigns set state = 'CLOSED', closed_at = now() where id = ?::uuid", open);
        detail(creator, open).andExpect(status().isOk()).andExpect(jsonPath("$.campaign.state").value("closed"));
        notFound(stranger, open);

        String second = campaign(brand, new Spec());
        applied(creator, second);
        asSystem("update users set status = 'SUSPENDED' where id = ?::uuid", brand.id());
        detail(creator, second).andExpect(status().isOk())
                .andExpect(jsonPath("$.brand.name").value("Zain Cafe"))
                .andExpect(jsonPath("$.applyAs.blockedBy").value("invalid_state"));
        notFound(stranger, second);
    }

    @Test
    @DisplayName("FR-03: the owner's and the admin's answers are unchanged: counts, and nothing of the creator's side")
    void ownerAndAdminUnchanged() throws Exception {
        Account brand = approved("BRAND", "Zain Cafe");
        Account otherBrand = approved("BRAND", "Other brand");
        String id = campaign(brand, new Spec());

        detail(brand, id).andExpect(status().isOk())
                .andExpect(jsonPath("$.counts.applicants").value(0))
                .andExpect(jsonPath("$.myApplication").value(nullValue()))
                .andExpect(jsonPath("$.eligible").value(false))
                .andExpect(jsonPath("$.closesInDays").value(nullValue()))
                .andExpect(jsonPath("$.applyAs").value(nullValue()));
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/api/v1/campaigns/" + id)
                        .header(HttpHeaders.AUTHORIZATION, adminAuth()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.counts.applicants").value(0))
                .andExpect(jsonPath("$.applyAs").value(nullValue()));
        notFound(otherBrand, id);
    }

    private void blocked(Account creator, String id, String code) throws Exception {
        detail(creator, id).andExpect(status().isOk()).andExpect(jsonPath("$.applyAs.blockedBy").value(code));
    }

    private void notFound(Account account, String id) throws Exception {
        detail(account, id).andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("campaign_not_found"));
    }

    private void rate(Account creator, String platform, String format, long price) throws Exception {
        mvc.perform(post("/api/v1/me/rate-cards").header(HttpHeaders.AUTHORIZATION, creator.auth())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"platform\":\"%s\",\"format\":\"%s\",\"price\":%d,\"quantity\":1}".formatted(platform, format, price)))
                .andExpect(status().isCreated());
    }
}
