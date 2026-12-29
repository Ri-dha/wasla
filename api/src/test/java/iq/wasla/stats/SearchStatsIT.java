package iq.wasla.stats;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;

import iq.wasla.common.rls.RlsContext;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * FR-15, FR-16: creator search and the applicant list with platform stats: the platform,
 * follower and engagement filters, the sorts, and verified creators first (THE-24 ST-09).
 */
class SearchStatsIT extends StatsIntegrationTest {

    Account brand;
    /** In every creator's name, so a search sees only this test's creators. */
    String tag;
    Account big;
    Account small;
    Account lively;
    Account stale;
    Account none;
    Account lost;

    /**
     * big: Instagram 90,000 at 2.0% and TikTok 20,000 at 9.0%. small: Instagram 5,000 at 6.5%.
     * lively: TikTok 30,000 at 12.0%. stale: Instagram 500,000 at 15.0%, last synced 10 days ago, so
     * unverified. none: no account. lost: an Instagram account that was disconnected, which hides
     * the creator from search.
     */
    @BeforeEach
    void creators() throws Exception {
        brand = approved("BRAND", "Zain Cafe");
        tag = "S" + UUID.randomUUID().toString().substring(0, 8);
        none = approved("CREATOR", tag + " None");
        big = approved("CREATOR", tag + " Big");
        small = approved("CREATOR", tag + " Small");
        lively = approved("CREATOR", tag + " Lively");
        stale = approved("CREATOR", tag + " Stale");
        lost = approved("CREATOR", tag + " Lost");
        connect(big, "instagram", 90_000, 2.0);
        connect(big, "tiktok", 20_000, 9.0);
        connect(small, "instagram", 5_000, 6.5);
        connect(lively, "tiktok", 30_000, 12.0);
        String old = connect(stale, "instagram", 500_000, 15.0);
        asSystem("update social_accounts set last_synced_at = last_synced_at - interval '10 days' where id = ?::uuid", old);
        refreshDerived(stale);
        String gone = connect(lost, "instagram", 700_000, 20.0);
        asSystem("update social_accounts set status = 'DISCONNECTED' where id = ?::uuid", gone);
        refreshDerived(lost);
    }

    @Test
    @DisplayName("FR-16: with no stats filter a creator with no account is still found, Unverified and without numbers, below the verified ones")
    void everyoneAppearsVerifiedFirst() throws Exception {
        search(brand, "text", tag)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(5))
                // Verified, newest first; then the unverified, newest first.
                .andExpect(jsonPath("$.items[*].id", contains(id(lively), id(small), id(big), id(stale), id(none))))
                .andExpect(jsonPath("$.items[*].verified", contains(true, true, true, false, false)))
                .andExpect(jsonPath("$.items[2].accounts[*].platform", contains("instagram", "tiktok")))
                .andExpect(jsonPath("$.items[2].primary.platform").value("instagram"))
                .andExpect(jsonPath("$.items[2].primary.followers").value(90_000))
                .andExpect(jsonPath("$.items[2].primary.engagementRate").value(2.0))
                .andExpect(jsonPath("$.items[2].primary.avgViews").value(45_000))
                .andExpect(jsonPath("$.items[2].primary.ageDays").value(0))
                .andExpect(jsonPath("$.items[2].primary.stale").value(false))
                .andExpect(jsonPath("$.items[2].primary.handle").exists())
                .andExpect(jsonPath("$.items[3].primary.stale").value(true))
                .andExpect(jsonPath("$.items[3].primary.ageDays").value(10))
                .andExpect(jsonPath("$.items[4].accounts", hasSize(0)))
                .andExpect(jsonPath("$.items[4].primary", nullValue()));
    }

    @Test
    @DisplayName("FR-16: a creator whose accounts are all disconnected is hidden from search until one is connected again")
    void lostAccountsHideTheCreator() throws Exception {
        search(brand, "text", tag + " Lost").andExpect(jsonPath("$.total").value(0));
        search(adminAccount(), "text", tag + " Lost").andExpect(jsonPath("$.total").value(0));

        // A second account that works brings them back, with only that one on the card.
        connect(lost, "tiktok", 4_000, 3.0);
        search(brand, "text", tag + " Lost")
                .andExpect(jsonPath("$.items[*].id", contains(id(lost))))
                .andExpect(jsonPath("$.items[0].verified").value(true))
                .andExpect(jsonPath("$.items[0].accounts[*].platform", contains("tiktok")));

        // With no account left at all they are found like anyone who never connected.
        for (String accountId : RlsContext.asSystem(tx, () -> jdbc.queryForList("select a.id::text from social_accounts a"
                + " join creator_profiles p on p.id = a.creator_profile_id where p.user_id = ?::uuid", String.class, lost.id()))) {
            disconnect(lost, accountId).andExpect(status().isNoContent());
        }
        search(brand, "text", tag + " Lost")
                .andExpect(jsonPath("$.items[*].id", contains(id(lost))))
                .andExpect(jsonPath("$.items[0].verified").value(false))
                .andExpect(jsonPath("$.items[0].primary", nullValue()));
    }

    @Test
    @DisplayName("FR-15: the platform filter keeps creators with a connected account there, and their card leads with that account")
    void platformFilter() throws Exception {
        search(brand, "text", tag, "platform", "tiktok")
                .andExpect(jsonPath("$.items[*].id", contains(id(lively), id(big))))
                .andExpect(jsonPath("$.items[1].primary.platform").value("tiktok"))
                .andExpect(jsonPath("$.items[1].primary.followers").value(20_000))
                .andExpect(jsonPath("$.items[1].accounts", hasSize(2)));
        // A disconnected account does not count; a stale one does, ranked below.
        search(brand, "text", tag, "platform", "instagram")
                .andExpect(jsonPath("$.items[*].id", contains(id(small), id(big), id(stale))));
        search(brand, "text", tag, "platform", "youtube").andExpect(jsonPath("$.total").value(0));
        invalid(search(brand, "platform", "myspace"), "platform");
    }

    @Test
    @DisplayName("FR-15: the follower range reads the creator's largest account, or the chosen platform's, and leaves out creators without one")
    void followerRange() throws Exception {
        search(brand, "text", tag, "followersMin", "30000")
                .andExpect(jsonPath("$.items[*].id", contains(id(lively), id(big), id(stale))));
        search(brand, "text", tag, "followersMax", "30000")
                .andExpect(jsonPath("$.items[*].id", contains(id(lively), id(small))));
        search(brand, "text", tag, "followersMin", "5000", "followersMax", "30000")
                .andExpect(jsonPath("$.items[*].id", contains(id(lively), id(small))));
        // On TikTok alone Big has 20,000.
        search(brand, "text", tag, "platform", "tiktok", "followersMax", "25000")
                .andExpect(jsonPath("$.items[*].id", contains(id(big))));
        search(brand, "text", tag, "followersMin", "0")
                .andExpect(jsonPath("$.items[*].id", containsInAnyOrder(id(lively), id(small), id(big), id(stale))));
        invalid(search(brand, "followersMin", "-1"), "followersMin");
        invalid(search(brand, "followersMax", "1.5"), "followersMax");
    }

    @Test
    @DisplayName("FR-15: the engagement filter is a minimum rate in percent, on the same account")
    void engagementMinimum() throws Exception {
        search(brand, "text", tag, "engagementMin", "6.5")
                .andExpect(jsonPath("$.items[*].id", contains(id(lively), id(small), id(stale))));
        // Big's largest account is at 2.0%; its TikTok is at 9.0%.
        search(brand, "text", tag, "engagementMin", "8")
                .andExpect(jsonPath("$.items[*].id", contains(id(lively), id(stale))));
        search(brand, "text", tag, "platform", "tiktok", "engagementMin", "8")
                .andExpect(jsonPath("$.items[*].id", contains(id(lively), id(big))));
        invalid(search(brand, "engagementMin", "101"), "engagementMin");
        invalid(search(brand, "engagementMin", "-0.1"), "engagementMin");
    }

    @Test
    @DisplayName("FR-15, FR-16: sorted by followers, engagement or newest, an unverified creator stays below every verified one")
    void sorts() throws Exception {
        search(brand, "text", tag, "sort", "followers")
                .andExpect(jsonPath("$.items[*].id", contains(id(big), id(lively), id(small), id(stale), id(none))));
        search(brand, "text", tag, "sort", "engagement")
                .andExpect(jsonPath("$.items[*].id", contains(id(lively), id(small), id(big), id(stale), id(none))));
        search(brand, "text", tag, "sort", "newest")
                .andExpect(jsonPath("$.items[*].id", contains(id(lively), id(small), id(big), id(stale), id(none))));
        // With a platform the sort reads that platform's account.
        search(brand, "text", tag, "platform", "tiktok", "sort", "engagement")
                .andExpect(jsonPath("$.items[*].id", contains(id(lively), id(big))));
        search(brand, "text", tag, "platform", "instagram", "sort", "followers")
                .andExpect(jsonPath("$.items[*].id", contains(id(big), id(small), id(stale))));
        search(brand, "text", tag, "sort", "followers", "pageSize", "2", "page", "2")
                .andExpect(jsonPath("$.items[*].id", contains(id(small), id(stale))))
                .andExpect(jsonPath("$.pageCount").value(3))
                .andExpect(jsonPath("$.total").value(5));
        invalid(search(brand, "sort", "price"), "sort");
    }

    @Test
    @DisplayName("FR-16: the applicant list puts verified creators first, then the chosen sort, with follower and engagement numbers on each row")
    void applicantsVerifiedFirst() throws Exception {
        String campaign = campaign(brand, new Spec());
        String fromStale = applied(stale, campaign, 100_000);
        String fromBig = applied(big, campaign, 300_000);
        String fromNone = applied(none, campaign, 150_000);
        String fromSmall = applied(small, campaign, 200_000);
        String fromLively = applied(lively, campaign, 400_000);

        applicants(brand, campaign)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[*].application.id", contains(fromLively, fromSmall, fromBig, fromNone, fromStale)))
                .andExpect(jsonPath("$.items[*].creator.verified", contains(true, true, true, false, false)))
                .andExpect(jsonPath("$.items[2].creator.primary.followers").value(90_000))
                .andExpect(jsonPath("$.items[2].creator.primary.engagementRate").value(2.0))
                .andExpect(jsonPath("$.items[3].creator.primary", nullValue()))
                .andExpect(jsonPath("$.counts.newApplicants").value(5))
                .andExpect(jsonPath("$.counts.newVerifiedApplicants").value(3));
        applicants(brand, campaign, "sort", "price")
                .andExpect(jsonPath("$.items[*].application.id", contains(fromSmall, fromBig, fromLively, fromStale, fromNone)));
        applicants(brand, campaign, "sort", "followers")
                .andExpect(jsonPath("$.items[*].application.id", contains(fromBig, fromLively, fromSmall, fromStale, fromNone)));
        applicants(brand, campaign, "sort", "engagement")
                .andExpect(jsonPath("$.items[*].application.id", contains(fromLively, fromSmall, fromBig, fromStale, fromNone)));
        applicants(brand, campaign, "platform", "tiktok", "sort", "followers")
                .andExpect(jsonPath("$.items[*].application.id", contains(fromLively, fromBig)))
                .andExpect(jsonPath("$.items[1].creator.primary.platform").value("tiktok"))
                .andExpect(jsonPath("$.total").value(2));
        invalid(applicants(brand, campaign, "sort", "views"), "sort");
        invalid(applicants(brand, campaign, "platform", "myspace"), "platform");
    }

    private String id(Account creator) {
        return creatorProfileId(creator);
    }

    private static void invalid(org.springframework.test.web.servlet.ResultActions result, String field) throws Exception {
        result.andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("validation_failed"))
                .andExpect(jsonPath("$.fields." + field).exists());
    }

    private Account adminAccount() {
        return new Account("", adminAuth());
    }
}
