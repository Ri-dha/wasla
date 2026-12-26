package iq.wasla.deals;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** FR-23: what each side has not read of its threads, per deal and in total (THE-21). */
class UnreadIT extends DealsIntegrationTest {

    @Autowired
    DealBackfill backfill;

    @Test
    @DisplayName("FR-23: unread counts the other side's messages per deal and in total, never your own, and reading the thread clears it")
    void countsAndClears() throws Exception {
        Account brand = approved("BRAND", "Zain Cafe");
        Account creator = approved("CREATOR", "Ali Eats");
        Account other = approved("CREATOR", "Sara Travels");
        String campaign = campaign(brand, new Spec());
        String first = dealBetween(brand, creator, campaign, 250_000);
        String second = dealBetween(brand, other, campaign, 300_000);
        for (Account reader : new Account[] {brand, creator}) {
            messages(reader, first).andExpect(status().isOk());
        }
        messages(brand, second).andExpect(status().isOk());
        unread(brand, first, 0);
        unread(creator, first, 0);
        unreadMessages(brand).andExpect(status().isOk()).andExpect(jsonPath("$.total").value(0));

        sent(creator, first, "One");
        sent(creator, first, "Two");
        sent(other, second, "Three");
        sent(brand, first, "Mine");

        unread(brand, first, 2);
        unread(brand, second, 1);
        unread(creator, first, 1);
        unreadMessages(brand).andExpect(jsonPath("$.total").value(3));
        unreadMessages(creator).andExpect(jsonPath("$.total").value(1));
        myDeals(brand).andExpect(jsonPath("$.rows[?(@.deal.id == '" + first + "')].unreadMessages").value(2))
                .andExpect(jsonPath("$.rows[?(@.deal.id == '" + second + "')].unreadMessages").value(1));

        messages(brand, first, "limit", "1").andExpect(status().isOk());
        unread(brand, first, 0);
        unread(brand, second, 1);
        unreadMessages(brand).andExpect(jsonPath("$.total").value(1));
        unread(creator, first, 1);

        sent(creator, first, "Three more");
        unread(brand, first, 1);
        messages(brand, first).andExpect(status().isOk());
        messages(brand, second).andExpect(status().isOk());
        unreadMessages(brand).andExpect(jsonPath("$.total").value(0));
    }

    @Test
    @DisplayName("FR-23: a line my side caused is not unread for me and is for the other side; a line nobody caused counts for both")
    void myOwnLinesDoNotCount() throws Exception {
        Account brand = approved("BRAND", "Zain Cafe");
        Account creator = approved("CREATOR", "Ali Eats");
        String dealId = dealBetween(brand, creator);

        edit(brand, dealId, terms(300_000)).andExpect(status().isCreated());
        unread(brand, dealId, 0);
        unread(creator, dealId, 1);
        unreadMessages(brand).andExpect(jsonPath("$.total").value(0));
        unreadMessages(creator).andExpect(jsonPath("$.total").value(1));

        // The creator's acceptance, then the lock, which nobody is the author of.
        accept(creator, dealId, 2).andExpect(status().isOk()).andExpect(jsonPath("$.unreadMessages").value(2));
        unread(brand, dealId, 2);
        myDeals(brand).andExpect(jsonPath("$.rows[?(@.deal.id == '" + dealId + "')].unreadMessages").value(2));

        messages(creator, dealId).andExpect(status().isOk());
        markPaid(brand, payment(dealId, 1)).andExpect(status().isOk());
        unread(creator, dealId, 1);
        unread(brand, dealId, 2);
        confirm(creator, payment(dealId, 1)).andExpect(status().isOk());
        unread(creator, dealId, 1);
        unread(brand, dealId, 3);
        unreadMessages(brand).andExpect(jsonPath("$.total").value(3));
    }

    @Test
    @DisplayName("FR-23: the opening line is unread for nobody: a fresh deal and a deal that got its line at start-up both show 0 for both sides")
    void openingLineNeverCounts() throws Exception {
        Account brand = approved("BRAND", "Zain Cafe");
        Account creator = approved("CREATOR", "Ali Eats");
        String fresh = dealBetween(brand, creator);
        String older = dealBetween(brand, approved("CREATOR", "Sara Travels"));
        asOwner("delete from messages where deal_id = '" + java.util.UUID.fromString(older) + "'");
        assertThat(backfill.backfillOpeningLines()).isPositive();
        assertThat(one("select count(*) from messages where deal_id = ?::uuid and system_event = 'deal_created'", Integer.class, older)).isOne();

        unread(brand, fresh, 0);
        unread(creator, fresh, 0);
        unread(brand, older, 0);
        unreadMessages(brand).andExpect(jsonPath("$.total").value(0));
        unreadMessages(creator).andExpect(jsonPath("$.total").value(0));
        myDeals(brand).andExpect(jsonPath("$.rows[?(@.deal.id == '" + older + "')].unreadMessages").value(0));
    }

    @Test
    @DisplayName("FR-03: an admin has no unread messages, and reading a disputed thread changes nobody's count")
    void adminHasNone() throws Exception {
        Account brand = approved("BRAND", "Zain Cafe");
        Account creator = approved("CREATOR", "Ali Eats");
        Account admin = new Account("", adminAuth());
        String dealId = activeDeal(brand, creator);
        sent(creator, dealId, "Hello");
        asSystem("update deals set state = 'DISPUTED' where id = ?::uuid", dealId);

        unreadMessages(admin).andExpect(status().isOk()).andExpect(jsonPath("$.total").value(0));
        deal(admin, dealId).andExpect(jsonPath("$.unreadMessages").value(0));
        myDeals(admin).andExpect(jsonPath("$.rows[?(@.deal.id == '" + dealId + "')].unreadMessages").value(0));
        messages(admin, dealId).andExpect(status().isOk());
        unread(brand, dealId, 3);
        asSystem("update deals set state = 'ACTIVE' where id = ?::uuid", dealId);
    }

    private void unread(Account account, String dealId, int expected) throws Exception {
        deal(account, dealId).andExpect(status().isOk()).andExpect(jsonPath("$.unreadMessages").value(expected));
    }
}
