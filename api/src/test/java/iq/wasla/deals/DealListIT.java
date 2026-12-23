package iq.wasla.deals;

import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** PRD D1, FR-03: the deals list with its tabs, counts and each deal's next step (THE-18 D-08). */
class DealListIT extends DealsIntegrationTest {

    @Test
    @DisplayName("PRD D1: a party's deals come newest first with the other party, the campaign, the state, the price and the next step")
    void rowsForEachParty() throws Exception {
        Account brand = approved("BRAND", "Zain Cafe");
        Account creator = approved("CREATOR", "Ali Eats");
        Account second = approved("CREATOR", "Sara Travels");
        String campaign = campaign(brand, new Spec());
        String older = dealBetween(brand, creator, campaign, 250_000);
        String newer = dealBetween(brand, second, campaign, 310_000);
        accept(brand, older, 1).andExpect(status().isOk());

        myDeals(brand)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.rows", hasSize(2)))
                .andExpect(jsonPath("$.rows[0].deal.id").value(newer))
                .andExpect(jsonPath("$.rows[0].deal.state").value("negotiating"))
                .andExpect(jsonPath("$.rows[0].deal.totalPrice").value(310_000))
                .andExpect(jsonPath("$.rows[0].deal.currentVersion").value(1))
                .andExpect(jsonPath("$.rows[0].campaign.id").value(campaign))
                .andExpect(jsonPath("$.rows[0].campaign.title").value("Eid sweets box"))
                .andExpect(jsonPath("$.rows[0].creator.displayName").value("Sara Travels"))
                .andExpect(jsonPath("$.rows[0].creator.id").value(creatorProfileId(second)))
                .andExpect(jsonPath("$.rows[0].brand.name").value("Zain Cafe"))
                .andExpect(jsonPath("$.rows[0].deliverablesTotal").value(0))
                .andExpect(jsonPath("$.rows[0].nextStep").value("review_terms"))
                .andExpect(jsonPath("$.rows[1].deal.id").value(older))
                .andExpect(jsonPath("$.rows[1].nextStep").value("waiting_for_other_side"))
                .andExpect(jsonPath("$.counts.all").value(2))
                .andExpect(jsonPath("$.counts.negotiating").value(2));
        myDeals(creator)
                .andExpect(jsonPath("$.rows", hasSize(1)))
                .andExpect(jsonPath("$.rows[0].deal.id").value(older))
                .andExpect(jsonPath("$.rows[0].brand.name").value("Zain Cafe"))
                .andExpect(jsonPath("$.rows[0].brand.id").value(brandProfileId(brand)))
                .andExpect(jsonPath("$.rows[0].nextStep").value("review_terms"))
                .andExpect(jsonPath("$.counts.all").value(1));
        myDeals(approved("CREATOR", "Omar Cooks"))
                .andExpect(jsonPath("$.rows", hasSize(0)))
                .andExpect(jsonPath("$.counts.all").value(0));
    }

    @Test
    @DisplayName("PRD D1: each tab holds its states and the counts cover every tab whatever tab is asked for")
    void tabsAndCounts() throws Exception {
        Account brand = approved("BRAND", "Zain Cafe");
        String campaign = campaign(brand, new Spec());
        String negotiating = dealBetween(brand, approved("CREATOR", "Ali Eats"), campaign, 250_000);
        Account activeCreator = approved("CREATOR", "Sara Travels");
        String active = dealBetween(brand, activeCreator, campaign, 250_000);
        lock(brand, activeCreator, active);
        String cancelled = dealBetween(brand, approved("CREATOR", "Omar Cooks"), campaign, 250_000);
        cancel(brand, cancelled).andExpect(status().isOk());
        String inReview = stateOf(dealBetween(brand, approved("CREATOR", "Noor Bakes"), campaign, 250_000), "IN_REVIEW");
        String completed = stateOf(dealBetween(brand, approved("CREATOR", "Huda Reads"), campaign, 250_000), "COMPLETED");
        String disputed = stateOf(dealBetween(brand, approved("CREATOR", "Yusuf Runs"), campaign, 250_000), "DISPUTED");

        String[][] tabs = {{"negotiating", negotiating}, {"active", active}, {"in_review", inReview}, {"completed", completed}};
        for (String[] tab : tabs) {
            myDeals(brand, tab[0])
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.rows", hasSize(1)))
                    .andExpect(jsonPath("$.rows[0].deal.id").value(tab[1]))
                    .andExpect(jsonPath("$.counts.all").value(6))
                    .andExpect(jsonPath("$.counts.negotiating").value(1))
                    .andExpect(jsonPath("$.counts.active").value(1))
                    .andExpect(jsonPath("$.counts.inReview").value(1))
                    .andExpect(jsonPath("$.counts.completed").value(1))
                    .andExpect(jsonPath("$.counts.cancelledOrDisputed").value(2));
        }
        myDeals(brand, "cancelled_or_disputed")
                .andExpect(jsonPath("$.rows", hasSize(2)))
                .andExpect(jsonPath("$.rows[0].deal.id").value(disputed))
                .andExpect(jsonPath("$.rows[0].nextStep").value("with_admin"))
                .andExpect(jsonPath("$.rows[1].deal.id").value(cancelled))
                .andExpect(jsonPath("$.rows[1].nextStep").value("cancelled"));
        myDeals(brand, "all").andExpect(jsonPath("$.rows", hasSize(6)));
        myDeals(brand).andExpect(jsonPath("$.rows", hasSize(6)));
        myDeals(brand, "completed").andExpect(jsonPath("$.rows[0].nextStep").value("paid_and_confirmed"));
        myDeals(brand, "active")
                .andExpect(jsonPath("$.rows[0].deal.lockedVersion").value(1))
                .andExpect(jsonPath("$.rows[0].deliverablesTotal").value(1))
                .andExpect(jsonPath("$.rows[0].deliverablesApproved").value(0))
                .andExpect(jsonPath("$.rows[0].nextStep").value("waiting_for_creator"));
        myDeals(activeCreator, "active").andExpect(jsonPath("$.rows[0].nextStep").value("submit_deliverable"));
        refused(myDeals(brand, "archived"), 400, "validation_failed");
    }

    @Test
    @DisplayName("FR-03: an admin gets every deal, with the brand's next step; a signed-out request gets none")
    void adminSeesEveryDeal() throws Exception {
        Account brand = approved("BRAND", "Zain Cafe");
        Account otherBrand = approved("BRAND", "Noor Skincare");
        String first = dealBetween(brand, approved("CREATOR", "Ali Eats"));
        String second = dealBetween(otherBrand, approved("CREATOR", "Sara Travels"));
        Account admin = new Account("", adminAuth());

        myDeals(admin, "negotiating")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.rows[?(@.deal.id == '" + first + "')].brand.name").value("Zain Cafe"))
                .andExpect(jsonPath("$.rows[?(@.deal.id == '" + second + "')].brand.name").value("Noor Skincare"))
                .andExpect(jsonPath("$.rows[?(@.deal.id == '" + second + "')].nextStep").value("review_terms"));
        myDeals(brand).andExpect(jsonPath("$.rows", hasSize(1))).andExpect(jsonPath("$.rows[0].deal.id").value(first));
        mvc.perform(get("/api/v1/me/deals")).andExpect(status().isUnauthorized());
    }

    private String stateOf(String dealId, String state) {
        if (state.equals("COMPLETED")) {
            asSystem("update deals set state = 'ACTIVE' where id = ?::uuid", dealId);
        }
        asSystem("update deals set state = ?, completed_at = case when ? = 'COMPLETED' then now() end where id = ?::uuid",
                state, state, dealId);
        return dealId;
    }
}
