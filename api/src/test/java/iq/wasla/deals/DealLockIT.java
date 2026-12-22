package iq.wasla.deals;

import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** FR-03, FR-19: locking the terms creates the deal's deliverables and payments, for its two parties to read (THE-18). */
class DealLockIT extends DealsIntegrationTest {

    @Test
    @DisplayName("FR-19: locking creates one deliverable per terms deliverable and one payment per terms payment, with the totals")
    void lockingCreatesDeliverablesAndPayments() throws Exception {
        Account brand = approved("BRAND", "Zain Cafe");
        Account creator = approved("CREATOR", "Ali Eats");
        Spec spec = new Spec();
        spec.platforms = List.of("INSTAGRAM", "TIKTOK");
        spec.types = List.of("REEL", "VIDEO");
        String dealId = dealBetween(brand, creator, campaign(brand, spec), 250_001);
        String contentDate = TODAY.plusDays(20).toString();

        deal(brand, dealId).andExpect(jsonPath("$.deliverables", hasSize(0))).andExpect(jsonPath("$.payments", hasSize(0)));
        lock(brand, creator, dealId);

        for (Account party : new Account[] {brand, creator, new Account("", adminAuth())}) {
            deal(party, dealId)
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.deal.state").value("active"))
                    .andExpect(jsonPath("$.deliverablesTotal").value(2))
                    .andExpect(jsonPath("$.deliverablesApproved").value(0))
                    .andExpect(jsonPath("$.deliverables", hasSize(2)))
                    .andExpect(jsonPath("$.deliverables[0].id").isNotEmpty())
                    .andExpect(jsonPath("$.deliverables[0].dealId").value(dealId))
                    .andExpect(jsonPath("$.deliverables[0].title").value("1 reel"))
                    .andExpect(jsonPath("$.deliverables[0].type").value("reel"))
                    .andExpect(jsonPath("$.deliverables[0].platform").value("instagram"))
                    .andExpect(jsonPath("$.deliverables[0].dueDate").value(contentDate))
                    .andExpect(jsonPath("$.deliverables[0].state").value("todo"))
                    .andExpect(jsonPath("$.deliverables[0].postUrl").value(nullValue()))
                    .andExpect(jsonPath("$.deliverables[0].screenshot").value(nullValue()))
                    .andExpect(jsonPath("$.deliverables[0].submittedAt").value(nullValue()))
                    .andExpect(jsonPath("$.deliverables[1].title").value("1 video"))
                    .andExpect(jsonPath("$.deliverables[1].platform").value("tiktok"))
                    .andExpect(jsonPath("$.payments", hasSize(2)))
                    .andExpect(jsonPath("$.payments[0].dealId").value(dealId))
                    .andExpect(jsonPath("$.payments[0].sequence").value(1))
                    .andExpect(jsonPath("$.payments[0].amount").value(125_000))
                    .andExpect(jsonPath("$.payments[0].currency").value("IQD"))
                    .andExpect(jsonPath("$.payments[0].dueDate").value(TODAY.plusDays(7).toString()))
                    .andExpect(jsonPath("$.payments[0].state").value("pending"))
                    .andExpect(jsonPath("$.payments[0].trigger").value("on_start"))
                    .andExpect(jsonPath("$.payments[0].reference").value(nullValue()))
                    .andExpect(jsonPath("$.payments[0].receipt").value(nullValue()))
                    .andExpect(jsonPath("$.payments[0].markedPaidAt").value(nullValue()))
                    .andExpect(jsonPath("$.payments[1].sequence").value(2))
                    .andExpect(jsonPath("$.payments[1].amount").value(125_001))
                    .andExpect(jsonPath("$.payments[1].trigger").value("after_approval"))
                    .andExpect(jsonPath("$.payments[1].dueDate").value(TODAY.plusDays(27).toString()))
                    .andExpect(jsonPath("$.totals.agreed").value(250_001))
                    .andExpect(jsonPath("$.totals.owed").value(250_001))
                    .andExpect(jsonPath("$.totals.owedCount").value(2))
                    .andExpect(jsonPath("$.totals.outstanding").value(250_001))
                    .andExpect(jsonPath("$.totals.outstandingCount").value(2))
                    .andExpect(jsonPath("$.totals.overdue").value(0))
                    .andExpect(jsonPath("$.totals.markedPaid").value(0))
                    .andExpect(jsonPath("$.totals.confirmed").value(0))
                    .andExpect(jsonPath("$.revisionsLeft").value(1));
        }
        deal(brand, dealId).andExpect(jsonPath("$.nextStep").value("waiting_for_creator"));
        deal(creator, dealId).andExpect(jsonPath("$.nextStep").value("submit_deliverable"));
    }

    @Test
    @DisplayName("FR-03: nobody but the two parties and admins reads the deliverables and payments of a deal")
    void nobodyElseReadsThem() throws Exception {
        Account brand = approved("BRAND", "Zain Cafe");
        Account creator = approved("CREATOR", "Ali Eats");
        String dealId = dealBetween(brand, creator);
        lock(brand, creator, dealId);

        for (Account stranger : new Account[] {approved("BRAND", "Other Cafe"), approved("CREATOR", "Sara Travels")}) {
            refused(deal(stranger, dealId), 404, "deal_not_found");
            myDeals(stranger).andExpect(jsonPath("$.rows", hasSize(0)));
        }
    }

    @Test
    @DisplayName("PRD P3: a pending payment past its due date in Asia/Baghdad reads as overdue, counts in the totals and becomes the brand's next step")
    void overduePayments() throws Exception {
        Account brand = approved("BRAND", "Zain Cafe");
        Account creator = approved("CREATOR", "Ali Eats");
        String dealId = dealBetween(brand, creator);
        lock(brand, creator, dealId);

        iq.wasla.campaigns.TestClock.setBaghdad(TODAY.plusDays(7) + "T23:30:00");
        deal(brand, dealId).andExpect(jsonPath("$.payments[0].state").value("pending"))
                .andExpect(jsonPath("$.totals.overdueCount").value(0));

        iq.wasla.campaigns.TestClock.setBaghdad(TODAY.plusDays(10) + "T00:30:00");
        deal(brand, dealId)
                .andExpect(jsonPath("$.payments[0].state").value("overdue"))
                .andExpect(jsonPath("$.payments[1].state").value("pending"))
                .andExpect(jsonPath("$.totals.overdue").value(125_000))
                .andExpect(jsonPath("$.totals.overdueCount").value(1))
                .andExpect(jsonPath("$.totals.overdueMaxDays").value(3))
                .andExpect(jsonPath("$.totals.owed").value(250_000))
                .andExpect(jsonPath("$.nextStep").value("payment_overdue"));
        deal(creator, dealId).andExpect(jsonPath("$.nextStep").value("submit_deliverable"));
    }
}
