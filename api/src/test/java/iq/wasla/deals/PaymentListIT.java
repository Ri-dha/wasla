package iq.wasla.deals;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.hasItems;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;

import iq.wasla.campaigns.TestClock;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.web.MockHttpServletResponse;

/** PRD P3, P4, FR-03, FR-25, FR-27: the payments list across the viewer's deals, its totals and its CSV (THE-20 PY-04, PY-07). */
class PaymentListIT extends DealsIntegrationTest {

    private Account brand;
    private Account ali;
    private Account sara;
    private String confirmed;
    private String marked;
    private String overdue;
    private String pending;

    /**
     * Two active deals of 250,000 with one brand, each paid in halves due in 7 and 27 days: Ali's
     * first payment confirmed and second marked paid, Sara's both untouched. Nine days later Sara's
     * first is 2 days overdue.
     */
    private void twoDeals() throws Exception {
        brand = approved("BRAND", "Zain Cafe");
        ali = approved("CREATOR", "Ali Eats");
        sara = approved("CREATOR", "Sara Travels");
        Spec spec = new Spec();
        spec.title = "صندوق حلويات العيد";
        String campaign = campaign(brand, spec);
        String aliDeal = dealBetween(brand, ali, campaign, 250_000);
        String saraDeal = dealBetween(brand, sara, campaign, 250_000);
        lock(brand, ali, aliDeal);
        lock(brand, sara, saraDeal);
        confirmed = payment(aliDeal, 1);
        marked = payment(aliDeal, 2);
        overdue = payment(saraDeal, 1);
        pending = payment(saraDeal, 2);
        pay(brand, ali, confirmed);
        markPaid(brand, marked, "ZC, \\\"88\\\"", null).andExpect(status().isOk());
        TestClock.setBaghdad(TODAY.plusDays(9) + "T12:00:00");
    }

    @Test
    @DisplayName("FR-27, PRD P3, P4: the brand's list holds every payment of its deals, overdue first, with the deal, campaign and both parties; overdue is worked out in Baghdad")
    void everyPaymentWithTotals() throws Exception {
        twoDeals();

        payments(brand).andExpect(status().isOk())
                .andExpect(jsonPath("$.rows", hasSize(4)))
                .andExpect(jsonPath("$.rows[0].payment.id").value(overdue))
                .andExpect(jsonPath("$.rows[0].payment.state").value("overdue"))
                .andExpect(jsonPath("$.rows[0].daysOverdue").value(2))
                .andExpect(jsonPath("$.rows[0].of").value(2))
                .andExpect(jsonPath("$.rows[0].deal.state").value("active"))
                .andExpect(jsonPath("$.rows[0].campaign.title").value("صندوق حلويات العيد"))
                .andExpect(jsonPath("$.rows[0].brand.name").value("Zain Cafe"))
                .andExpect(jsonPath("$.rows[0].creator.displayName").value("Sara Travels"))
                .andExpect(jsonPath("$.rows[0].payment.can.markPaid").value(true))
                .andExpect(jsonPath("$.rows[1].payment.id").value(marked))
                .andExpect(jsonPath("$.rows[1].payment.state").value("marked_paid"))
                .andExpect(jsonPath("$.rows[1].payment.autoConfirmsOn").value(TODAY.plusDays(14).toString()))
                .andExpect(jsonPath("$.rows[1].daysOverdue").value(0))
                .andExpect(jsonPath("$.rows[2].payment.id").value(pending))
                .andExpect(jsonPath("$.rows[2].payment.state").value("pending"))
                .andExpect(jsonPath("$.rows[3].payment.id").value(confirmed))
                .andExpect(jsonPath("$.totals.agreed").value(500_000))
                .andExpect(jsonPath("$.totals.owed").value(250_000))
                .andExpect(jsonPath("$.totals.owedCount").value(2))
                .andExpect(jsonPath("$.totals.markedPaid").value(125_000))
                .andExpect(jsonPath("$.totals.markedPaidCount").value(1))
                .andExpect(jsonPath("$.totals.confirmed").value(125_000))
                .andExpect(jsonPath("$.totals.confirmedCount").value(1))
                .andExpect(jsonPath("$.totals.overdue").value(125_000))
                .andExpect(jsonPath("$.totals.overdueCount").value(1))
                .andExpect(jsonPath("$.totals.overdueMaxDays").value(2))
                .andExpect(jsonPath("$.totals.outstanding").value(375_000))
                .andExpect(jsonPath("$.totals.outstandingCount").value(3));

        TestClock.setBaghdad(TODAY.plusDays(7) + "T23:59:00");
        payments(brand, "overdue").andExpect(jsonPath("$.rows", hasSize(0))).andExpect(jsonPath("$.totals.overdue").value(0));
        TestClock.setBaghdad(TODAY.plusDays(8) + "T00:01:00");
        payments(brand, "overdue").andExpect(jsonPath("$.rows", hasSize(1))).andExpect(jsonPath("$.rows[0].daysOverdue").value(1));
    }

    @Test
    @DisplayName("PRD P4: each state tab holds its payments, overdue apart from pending; the totals cover every state whatever tab is asked for")
    void tabs() throws Exception {
        twoDeals();

        String[][] tabs = {{"overdue", overdue}, {"pending", pending}, {"marked_paid", marked}, {"confirmed", confirmed}};
        for (String[] tab : tabs) {
            payments(brand, tab[0]).andExpect(status().isOk())
                    .andExpect(jsonPath("$.rows", hasSize(1)))
                    .andExpect(jsonPath("$.rows[0].payment.id").value(tab[1]))
                    .andExpect(jsonPath("$.totals.agreed").value(500_000))
                    .andExpect(jsonPath("$.totals.outstandingCount").value(3));
        }
        refused(payments(brand, "paid"), 400, "validation_failed");
    }

    @Test
    @DisplayName("FR-03, FR-27: a creator's list holds only their own deals, a stranger's nothing, an admin's every payment; a cancelled deal's payments are left out; signed out gets 401")
    void whoSeesWhat() throws Exception {
        twoDeals();

        payments(ali).andExpect(jsonPath("$.rows", hasSize(2)))
                .andExpect(jsonPath("$.rows[0].payment.id").value(marked))
                .andExpect(jsonPath("$.rows[0].payment.can.confirm").value(true))
                .andExpect(jsonPath("$.rows[0].payment.can.unmark").value(false))
                .andExpect(jsonPath("$.rows[1].payment.id").value(confirmed))
                .andExpect(jsonPath("$.totals.agreed").value(250_000))
                .andExpect(jsonPath("$.totals.outstanding").value(125_000));
        payments(sara, "overdue").andExpect(jsonPath("$.rows", hasSize(1))).andExpect(jsonPath("$.rows[0].payment.id").value(overdue));
        payments(approved("BRAND", "Dijla Books")).andExpect(status().isOk()).andExpect(jsonPath("$.rows", hasSize(0)))
                .andExpect(jsonPath("$.totals.agreed").value(0));
        Account admin = new Account("", adminAuth());
        payments(admin).andExpect(jsonPath("$.rows[*].payment.id", hasItems(confirmed, marked, overdue, pending)));
        payments(admin, "marked_paid").andExpect(jsonPath("$.rows[*].payment.can.unmark", everyItem(is(false))))
                .andExpect(jsonPath("$.rows[*].payment.can.confirm", everyItem(is(false))));
        mvc.perform(get("/api/v1/me/payments")).andExpect(status().isUnauthorized());

        asSystem("update deals set state = 'CANCELLED', cancelled_at = now() where id = (select deal_id from payments where id = ?::uuid)", overdue);
        payments(brand).andExpect(jsonPath("$.rows", hasSize(2))).andExpect(jsonPath("$.totals.agreed").value(250_000));
        asSystem("update deals set state = 'ACTIVE', cancelled_at = null where id = (select deal_id from payments where id = ?::uuid)", overdue);
    }

    @Test
    @DisplayName("PRD P4: the CSV download holds the same rows under a header row, UTF-8 with a byte order mark, ISO dates, whole dinars, as an attachment")
    void csv() throws Exception {
        twoDeals();
        markPaid(brand, pending, "=1+1", null).andExpect(status().isOk());

        MockHttpServletResponse response = csv(brand).andExpect(status().isOk()).andReturn().getResponse();

        assertThat(response.getContentType()).isEqualTo("text/csv;charset=UTF-8");
        assertThat(response.getHeader(HttpHeaders.CONTENT_DISPOSITION))
                .isEqualTo("attachment; filename=\"wasla-payments-" + TODAY.plusDays(9) + ".csv\"");
        byte[] bytes = response.getContentAsByteArray();
        assertThat(bytes).startsWith(0xEF, 0xBB, 0xBF);
        String[] lines = new String(bytes, 3, bytes.length - 3, StandardCharsets.UTF_8).split("\r\n");
        assertThat(lines).hasSize(5);
        assertThat(lines[0]).isEqualTo("campaign,brand,creator,payment,of,amount,currency,due_date,state,days_overdue,"
                + "reference,marked_paid_at,confirmed_at,deal_id,payment_id");
        assertThat(lines[1]).startsWith("صندوق حلويات العيد,Zain Cafe,Sara Travels,1,2,125000,IQD," + TODAY.plusDays(7) + ",overdue,2,,,,")
                .endsWith("," + overdue);
        String quoted = line(lines, marked);
        assertThat(quoted).contains("Ali Eats,2,2,125000,IQD," + TODAY.plusDays(27) + ",marked_paid,0,\"ZC, \"\"88\"\"\",");
        assertThat(quoted.split(",\"ZC, \"\"88\"\"\",")[1].split(",")[0]).matches("\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}(\\.\\d+)?Z");
        assertThat(line(lines, pending)).contains("Sara Travels,2,2,125000,IQD," + TODAY.plusDays(27) + ",marked_paid,0,'=1+1,");
        assertThat(lines[4]).contains(",confirmed,0,,").endsWith("," + confirmed);

        String onlyConfirmed = new String(csv(ali, "confirmed").andReturn().getResponse().getContentAsByteArray(), StandardCharsets.UTF_8);
        assertThat(onlyConfirmed.split("\r\n")).hasSize(2);
        assertThat(onlyConfirmed).contains(confirmed).doesNotContain(marked);
        refused(csv(brand, "paid"), 400, "validation_failed");
        mvc.perform(get("/api/v1/me/payments.csv")).andExpect(status().isUnauthorized());
        payments(brand, "confirmed").andExpect(jsonPath("$.rows[0].payment.receipt").value(nullValue()));
    }

    private static String line(String[] lines, String paymentId) {
        return java.util.Arrays.stream(lines).filter(line -> line.endsWith("," + paymentId)).findFirst().orElseThrow();
    }

    private org.springframework.test.web.servlet.ResultActions csv(Account account, String... state) throws Exception {
        var request = get("/api/v1/me/payments.csv").header(HttpHeaders.AUTHORIZATION, account.auth());
        return mvc.perform(state.length == 0 ? request : request.param("state", state[0]));
    }
}
