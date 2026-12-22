package iq.wasla.campaigns;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import iq.wasla.common.audit.AuditLog;
import iq.wasla.common.audit.AuditLogRepository;
import iq.wasla.common.rls.RlsContext;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.ResultActions;

/** PRD C5, FR-03, FR-13: a brand shortlists, accepts or rejects an application (THE-16 AP-10). */
class ApplicationDecisionIT extends CampaignsIntegrationTest {

    private static final String[] MOVES = {"shortlist", "unshortlist", "accept", "reject"};

    @Autowired
    AuditLogRepository auditRows;

    @Test
    @DisplayName("FR-13: shortlist, take off the shortlist, shortlist again and accept; each move writes an audit row with the brand as actor")
    void shortlistThenAccept() throws Exception {
        Account brand = approved("BRAND", "Zain Cafe");
        Account creator = approved("CREATOR", "Ali Eats");
        String campaign = campaign(brand, new Spec());
        String id = applied(creator, campaign);

        decide(brand, id, "shortlist")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(id))
                .andExpect(jsonPath("$.state").value("shortlisted"))
                .andExpect(jsonPath("$.decidedAt").value(nullValue()))
                .andExpect(jsonPath("$.seenByBrand").value(true))
                .andExpect(jsonPath("$.pitch").value("I film food every week."));
        decide(brand, id, "unshortlist")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.state").value("applied"))
                .andExpect(jsonPath("$.decidedAt").value(nullValue()));
        decide(brand, id, "shortlist").andExpect(status().isOk());
        decide(brand, id, "accept")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.state").value("accepted"))
                .andExpect(jsonPath("$.decidedAt").isNotEmpty())
                .andExpect(jsonPath("$.dealId").isNotEmpty());

        UUID creatorId = UUID.fromString(creator.id());
        UUID brandId = UUID.fromString(brand.id());
        assertThat(audit(id)).extracting(AuditLog::getAction, AuditLog::getFromState, AuditLog::getToState, AuditLog::getActorId)
                .containsExactly(tuple("applied", null, "APPLIED", creatorId),
                        tuple("shortlisted", "APPLIED", "SHORTLISTED", brandId),
                        tuple("unshortlisted", "SHORTLISTED", "APPLIED", brandId),
                        tuple("shortlisted", "APPLIED", "SHORTLISTED", brandId),
                        tuple("accepted", "SHORTLISTED", "ACCEPTED", brandId));
        mvc.perform(get("/api/v1/me/applications").header(HttpHeaders.AUTHORIZATION, creator.auth()))
                .andExpect(jsonPath("$.rows[0].application.state").value("accepted"))
                .andExpect(jsonPath("$.rows[0].application.dealId").isNotEmpty())
                .andExpect(jsonPath("$.rows[0].dealState").value("negotiating"))
                .andExpect(jsonPath("$.counts.accepted").value(1));
    }

    @Test
    @DisplayName("FR-13: every move the state does not allow answers invalid_state and changes nothing")
    void refusedMoves() throws Exception {
        Account brand = approved("BRAND", "Zain Cafe");
        Account creator = approved("CREATOR", "Ali Eats");
        String campaign = campaign(brand, new Spec());
        String id = applied(creator, campaign);
        Map<String, Set<String>> allowed = Map.of(
                "APPLIED", Set.of("shortlist", "accept", "reject"),
                "SHORTLISTED", Set.of("unshortlist", "accept", "reject"),
                "ACCEPTED", Set.of(), "REJECTED", Set.of(), "WITHDRAWN", Set.of(), "INVITED", Set.of(), "DECLINED", Set.of());

        for (var entry : allowed.entrySet()) {
            for (String move : MOVES) {
                asSystem("update applications set state = ? where id = ?::uuid", entry.getKey(), id);
                if (entry.getValue().contains(move) && move.equals("accept")) {
                    // Accepting opens a deal, once per application: each accept gets its own.
                    String other = applied(approved("CREATOR", "Sara Travels"), campaign);
                    asSystem("update applications set state = ? where id = ?::uuid", entry.getKey(), other);
                    decide(brand, other, move).andExpect(status().isOk());
                } else if (entry.getValue().contains(move)) {
                    decide(brand, id, move).andExpect(status().isOk());
                } else {
                    refused(decide(brand, id, move), 409, "invalid_state");
                    assertThat(state(id)).isEqualTo(entry.getKey());
                }
            }
        }
        assertThat(audit(id)).hasSize(5);
    }

    @Test
    @DisplayName("FR-13, FR-11: a rejection is final: the brand cannot bring it back and the creator cannot apply to that campaign again")
    void rejectionIsFinal() throws Exception {
        Account brand = approved("BRAND", "Zain Cafe");
        Account creator = approved("CREATOR", "Ali Eats");
        String campaign = campaign(brand, new Spec());
        String id = applied(creator, campaign);

        decide(brand, id, "reject")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.state").value("rejected"))
                .andExpect(jsonPath("$.decidedAt").isNotEmpty());

        for (String move : MOVES) {
            refused(decide(brand, id, move), 409, "invalid_state");
        }
        refused(apply(creator, campaign, "{\"pitch\":\"Once more\",\"proposedPrice\":200000}"), 409, "already_applied");
        refused(withdraw(creator, id), 409, "invalid_state");
        detail(creator, campaign).andExpect(jsonPath("$.applyAs.blockedBy").value("already_applied"));
        assertThat(state(id)).isEqualTo("REJECTED");
        assertThat(audit(id)).extracting(AuditLog::getAction, AuditLog::getActorId)
                .containsExactly(tuple("applied", UUID.fromString(creator.id())), tuple("rejected", UUID.fromString(brand.id())));
        mvc.perform(get("/api/v1/me/applications").header(HttpHeaders.AUTHORIZATION, creator.auth()))
                .andExpect(jsonPath("$.rows[0].application.state").value("rejected"))
                .andExpect(jsonPath("$.counts.rejected").value(1));
    }

    @Test
    @DisplayName("FR-13: the brand keeps deciding after the campaign closed, and not on a completed campaign")
    void afterTheCampaignClosed() throws Exception {
        Account brand = approved("BRAND", "Zain Cafe");
        String campaign = campaign(brand, new Spec());
        String first = applied(approved("CREATOR", "Ali Eats"), campaign);
        String second = applied(approved("CREATOR", "Sara Travels"), campaign);
        String third = applied(approved("CREATOR", "Omar Cooks"), campaign);
        asSystem("update campaigns set state = 'CLOSED', closed_at = now() where id = ?::uuid", campaign);

        decide(brand, first, "shortlist").andExpect(status().isOk());
        decide(brand, first, "accept").andExpect(status().isOk()).andExpect(jsonPath("$.state").value("accepted"));
        decide(brand, second, "reject").andExpect(status().isOk()).andExpect(jsonPath("$.state").value("rejected"));

        asSystem("update campaigns set state = 'COMPLETED' where id = ?::uuid", campaign);
        for (String move : new String[] {"shortlist", "accept", "reject"}) {
            refused(decide(brand, third, move), 409, "invalid_state");
        }
        assertThat(state(third)).isEqualTo("APPLIED");
    }

    @Test
    @DisplayName("FR-13: a creator suspended after applying cannot be accepted, and can still be rejected")
    void suspendedCreator() throws Exception {
        Account brand = approved("BRAND", "Zain Cafe");
        Account creator = approved("CREATOR", "Ali Eats");
        String campaign = campaign(brand, new Spec());
        String id = applied(creator, campaign);
        asSystem("update users set status = 'SUSPENDED' where id = ?::uuid", creator.id());

        refused(decide(brand, id, "accept"), 409, "creator_unavailable");
        assertThat(state(id)).isEqualTo("APPLIED");
        decide(brand, id, "shortlist").andExpect(status().isOk());
        refused(decide(brand, id, "accept"), 409, "creator_unavailable");
        decide(brand, id, "reject").andExpect(status().isOk());
    }

    @Test
    @DisplayName("FR-03: another brand's application answers not found; deciding is for brands only")
    void othersAreRefused() throws Exception {
        Account brand = approved("BRAND", "Zain Cafe");
        Account other = approved("BRAND", "Other Cafe");
        Account creator = approved("CREATOR", "Ali Eats");
        String id = applied(creator, campaign(brand, new Spec()));

        for (String move : MOVES) {
            refused(decide(other, id, move), 404, "application_not_found");
            refused(decide(brand, UUID.randomUUID().toString(), move), 404, "application_not_found");
            refused(decide(brand, "not-an-id", move), 404, "application_not_found");
            decide(creator, id, move).andExpect(status().isForbidden());
            mvc.perform(post("/api/v1/me/applications/" + id + "/" + move).header(HttpHeaders.AUTHORIZATION, adminAuth()))
                    .andExpect(status().isForbidden());
            mvc.perform(post("/api/v1/me/applications/" + id + "/" + move)).andExpect(status().isUnauthorized());
        }
        assertThat(state(id)).isEqualTo("APPLIED");
        assertThat(audit(id)).hasSize(1);
    }

    private static void refused(ResultActions result, int status, String code) throws Exception {
        result.andExpect(status().is(status)).andExpect(jsonPath("$.code").value(code));
    }

    private String state(String applicationId) {
        return RlsContext.asSystem(tx, () -> jdbc.queryForObject(
                "select state from applications where id = ?::uuid", String.class, applicationId));
    }

    private List<AuditLog> audit(String applicationId) {
        return RlsContext.asSystem(tx,
                () -> auditRows.findByEntityTypeAndEntityIdOrderByCreatedAtAsc("application", UUID.fromString(applicationId)));
    }
}
