package iq.wasla.deals;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Clock;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;

import com.jayway.jsonpath.JsonPath;

import iq.wasla.campaigns.CampaignRules;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** PRD D6, FR-23: the thread gets one line for each thing that happens to the deal, with its facts (THE-21 M-03). */
class SystemLinesIT extends DealsIntegrationTest {

    @Autowired
    PaymentAutoConfirmJob job;

    @Test
    @DisplayName("FR-23: terms edited, accepted and locked; a deliverable submitted, sent back and approved; a payment marked, taken back, reported, confirmed and confirmed automatically; the deal completed: one line each, in order with the messages around them")
    void oneLinePerEvent() throws Exception {
        Account brand = approved("BRAND", "Zain Cafe");
        Account creator = approved("CREATOR", "Ali Eats");
        String dealId = dealBetween(brand, creator);

        sent(creator, dealId, "Can we do 300?");
        edit(brand, dealId, terms(300_000)).andExpect(status().isCreated());
        accept(creator, dealId, 2).andExpect(status().isOk()).andExpect(jsonPath("$.deal.state").value("active"));
        String reel = deliverable(dealId, 1);
        submit(creator, reel).andExpect(status().isOk());
        requestChanges(brand, reel, "Brighter please").andExpect(status().isOk());
        sent(brand, dealId, "Just the first seconds");
        submit(creator, reel).andExpect(status().isOk());
        approve(brand, reel).andExpect(status().isOk());
        String first = payment(dealId, 1);
        markPaid(brand, first).andExpect(status().isOk());
        unmark(brand, first).andExpect(status().isOk());
        markPaid(brand, first).andExpect(status().isOk());
        notReceived(creator, first, "Nothing arrived").andExpect(status().isOk());
        markPaid(brand, first).andExpect(status().isOk());
        confirm(creator, first).andExpect(status().isOk());
        markPaid(brand, payment(dealId, 2)).andExpect(status().isOk());
        job.confirmOverdue(Clock.fixed(TODAY.plusDays(40).atTime(LocalTime.parse("00:20")).atZone(CampaignRules.BAGHDAD).toInstant(),
                ZoneOffset.UTC));
        assertThat(dealState(dealId)).isEqualTo("COMPLETED");

        String thread = messages(brand, dealId, "limit", "100").andExpect(status().isOk())
                .andExpect(jsonPath("$.hasMore").value(false)).andReturn().getResponse().getContentAsString();
        List<Map<String, Object>> lines = JsonPath.read(thread, "$.messages");
        assertThat(lines).extracting(SystemLinesIT::label).containsExactly(
                "deal_created creator {actor=Ali Eats, amount=250000, pitch=I film food every week., source=application}",
                "Can we do 300?",
                "terms_edited brand {actor=Zain Cafe, version=2}",
                "terms_accepted creator {actor=Ali Eats, version=2}",
                "terms_locked null {version=2}",
                "deliverable_submitted creator {actor=Ali Eats, title=Unboxing reel}",
                "changes_requested brand {actor=Zain Cafe, title=Unboxing reel}",
                "Just the first seconds",
                "deliverable_submitted creator {actor=Ali Eats, title=Unboxing reel}",
                "deliverable_approved brand {actor=Zain Cafe, title=Unboxing reel}",
                "payment_marked_paid brand {actor=Zain Cafe, amount=150000, sequence=1}",
                "payment_unmarked brand {actor=Zain Cafe, amount=150000, sequence=1}",
                "payment_marked_paid brand {actor=Zain Cafe, amount=150000, sequence=1}",
                "payment_not_received creator {actor=Ali Eats, amount=150000, sequence=1}",
                "payment_marked_paid brand {actor=Zain Cafe, amount=150000, sequence=1}",
                "payment_confirmed creator {actor=Ali Eats, amount=150000, sequence=1}",
                "payment_marked_paid brand {actor=Zain Cafe, amount=150000, sequence=2}",
                "payment_auto_confirmed null {amount=150000, sequence=2}",
                "deal_completed null {}");

        messages(creator, dealId, "limit", "100")
                .andExpect(jsonPath("$.messages[2].authorUserId").value(brand.id()))
                .andExpect(jsonPath("$.messages[2].authorName").value("Zain Cafe"))
                .andExpect(jsonPath("$.messages[2].body").value(""))
                .andExpect(jsonPath("$.messages[4].authorUserId").value(nullValue()))
                .andExpect(jsonPath("$.messages[4].authorName").value(""))
                .andExpect(jsonPath("$.messages[17].authorUserId").value(nullValue()))
                .andExpect(jsonPath("$.messages[18].authorParty").value(nullValue()));
    }

    @Test
    @DisplayName("FR-23: accepting the first terms and cancelling each leave a line naming the side that did it; a replaced submission leaves a second line")
    void acceptAndCancel() throws Exception {
        Account brand = approved("BRAND", "Zain Cafe");
        Account creator = approved("CREATOR", "Ali Eats");
        String cancelled = dealBetween(brand, creator);
        accept(brand, cancelled, 1).andExpect(status().isOk());
        accept(brand, cancelled, 1).andExpect(status().isOk());
        cancel(creator, cancelled).andExpect(status().isOk());

        String thread = messages(brand, cancelled).andReturn().getResponse().getContentAsString();
        assertThat(JsonPath.<List<Map<String, Object>>>read(thread, "$.messages")).extracting(SystemLinesIT::label).containsExactly(
                "deal_created creator {actor=Ali Eats, amount=250000, pitch=I film food every week., source=application}",
                "terms_accepted brand {actor=Zain Cafe, version=1}",
                "deal_cancelled creator {actor=Ali Eats}");

        String running = activeDeal(brand, approved("CREATOR", "Sara Travels"));
        assertThat(systemEvents(brand, running)).containsExactly("deal_created", "terms_accepted", "terms_accepted", "terms_locked");
    }

    @Test
    @DisplayName("FR-23: a move that is refused leaves no line")
    void refusedMoveLeavesNoLine() throws Exception {
        Account brand = approved("BRAND", "Zain Cafe");
        Account creator = approved("CREATOR", "Ali Eats");
        String dealId = activeDeal(brand, creator);
        List<String> before = systemEvents(brand, dealId);

        refused(approve(brand, deliverable(dealId, 1)), 409, "invalid_state");
        refused(confirm(creator, payment(dealId, 1)), 409, "invalid_state");
        markPaid(creator, payment(dealId, 1)).andExpect(status().isForbidden());
        refused(cancel(brand, dealId), 409, "invalid_state");

        assertThat(systemEvents(creator, dealId)).isEqualTo(before);
    }

    /** A message as one line: its text, or its event, the side behind it and its facts. */
    @SuppressWarnings("unchecked")
    private static String label(Map<String, Object> message) {
        if ("user".equals(message.get("kind"))) {
            return (String) message.get("body");
        }
        Map<String, Object> system = (Map<String, Object>) message.get("system");
        return system.get("event") + " " + message.get("authorParty") + " " + new java.util.TreeMap<>((Map<String, Object>) system.get("params"));
    }
}
