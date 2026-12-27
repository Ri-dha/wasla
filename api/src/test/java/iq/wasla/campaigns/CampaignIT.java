package iq.wasla.campaigns;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import com.jayway.jsonpath.JsonPath;

import iq.wasla.IntegrationTest;
import iq.wasla.Signups;
import iq.wasla.accounts.AccountMailer;
import iq.wasla.common.audit.AuditLog;
import iq.wasla.common.audit.AuditLogRepository;
import iq.wasla.common.rls.RlsContext;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.ObjectMapper;

/** PRD C1, C2, FR-02, FR-03, FR-08, FR-09: the brand's campaigns from draft to closed, end to end. */
@AutoConfigureMockMvc
class CampaignIT extends IntegrationTest {

    private static final String MINE = "/api/v1/me/campaigns";
    private static final AtomicInteger IP = new AtomicInteger(1);
    private static final LocalDate TODAY = LocalDate.now(CampaignRules.BAGHDAD);
    private static final String DEADLINE = TODAY.plusDays(10).toString();
    private static final String CONTENT_DUE = TODAY.plusDays(20).toString();

    @Autowired
    MockMvc mvc;

    @MockitoBean
    AccountMailer mailer;

    @Autowired
    JwtEncoder jwtEncoder;

    @Autowired
    AuditLogRepository auditRows;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    TransactionTemplate tx;

    @Autowired
    ObjectMapper json;

    record Account(String id, String auth) {
    }

    @Test
    @DisplayName("FR-08: a draft needs only a title; it is listed under Draft with honest zero counts")
    void createADraftWithOnlyATitle() throws Exception {
        Account brand = signUp("BRAND");

        String id = JsonPath.read(send(brand, post(MINE), "{\"title\":\"  Eid sweets box \"}")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").isNotEmpty())
                .andExpect(jsonPath("$.brandId").value(profileId(brand)))
                .andExpect(jsonPath("$.title").value("Eid sweets box"))
                .andExpect(jsonPath("$.summary").value(""))
                .andExpect(jsonPath("$.brief").value(""))
                .andExpect(jsonPath("$.requirements", hasSize(0)))
                .andExpect(jsonPath("$.platforms", hasSize(0)))
                .andExpect(jsonPath("$.deliverableTypes", hasSize(0)))
                .andExpect(jsonPath("$.budgetMin").value(nullValue()))
                .andExpect(jsonPath("$.budgetMax").value(nullValue()))
                .andExpect(jsonPath("$.nicheIds", hasSize(0)))
                .andExpect(jsonPath("$.targetCountry").value("IQ"))
                .andExpect(jsonPath("$.followerMin").value(0))
                .andExpect(jsonPath("$.applicationDeadline").value(nullValue()))
                .andExpect(jsonPath("$.contentDueDate").value(nullValue()))
                .andExpect(jsonPath("$.state").value("draft"))
                .andExpect(jsonPath("$.createdAt").isNotEmpty())
                .andExpect(jsonPath("$.publishedAt").value(nullValue()))
                .andExpect(jsonPath("$.closedAt").value(nullValue()))
                .andReturn().getResponse().getContentAsString(), "$.id");

        mvc.perform(get(MINE).param("state", "draft").header(HttpHeaders.AUTHORIZATION, brand.auth()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.rows", hasSize(1)))
                .andExpect(jsonPath("$.rows[0].campaign.id").value(id))
                .andExpect(jsonPath("$.rows[0].counts.applicants").value(0))
                .andExpect(jsonPath("$.rows[0].counts.newApplicants").value(0))
                .andExpect(jsonPath("$.rows[0].counts.newVerifiedApplicants").value(0))
                .andExpect(jsonPath("$.rows[0].counts.shortlisted").value(0))
                .andExpect(jsonPath("$.rows[0].counts.invited").value(0))
                .andExpect(jsonPath("$.rows[0].counts.rejected").value(0))
                .andExpect(jsonPath("$.rows[0].counts.deals").value(0))
                .andExpect(jsonPath("$.rows[0].counts.dealsInProgress").value(0))
                .andExpect(jsonPath("$.countsByState.draft").value(1))
                .andExpect(jsonPath("$.countsByState.all").value(1));
    }

    @Test
    @DisplayName("PRD C1, FR-08: a brand fills in every field of a draft and reads it back with its brand and counts")
    void editADraftAndReadItBack() throws Exception {
        Account brand = signUp("BRAND");
        String id = create(brand, "{\"title\":\"Eid sweets box\"}");

        send(brand, put(MINE + "/" + id), body(Map.of()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.state").value("draft"));

        mvc.perform(get("/api/v1/campaigns/" + id).header(HttpHeaders.AUTHORIZATION, brand.auth()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.campaign.title").value("Eid sweets box"))
                .andExpect(jsonPath("$.campaign.summary").value("Open the box on camera."))
                .andExpect(jsonPath("$.campaign.brief").value("Open the box on camera. Show every piece."))
                .andExpect(jsonPath("$.campaign.requirements", contains("One reel", "Two stories")))
                .andExpect(jsonPath("$.campaign.platforms", contains("instagram", "tiktok")))
                .andExpect(jsonPath("$.campaign.deliverableTypes", contains("reel", "story", "video")))
                .andExpect(jsonPath("$.campaign.budgetMin").value(200000))
                .andExpect(jsonPath("$.campaign.budgetMax").value(400000))
                .andExpect(jsonPath("$.campaign.nicheIds", contains("food", "travel")))
                .andExpect(jsonPath("$.campaign.targetCountry").value("IQ"))
                .andExpect(jsonPath("$.campaign.followerMin").value(10000))
                .andExpect(jsonPath("$.campaign.applicationDeadline").value(DEADLINE))
                .andExpect(jsonPath("$.campaign.contentDueDate").value(CONTENT_DUE))
                .andExpect(jsonPath("$.brand.id").value(profileId(brand)))
                .andExpect(jsonPath("$.brand.name").value("Campaign brand"))
                .andExpect(jsonPath("$.counts.applicants").value(0))
                .andExpect(jsonPath("$.counts.deals").value(0))
                .andExpect(jsonPath("$.myApplication").value(nullValue()))
                .andExpect(jsonPath("$.eligible").value(false))
                .andExpect(jsonPath("$.closesInDays").value(nullValue()))
                .andExpect(jsonPath("$.applyAs").value(nullValue()));

        send(brand, put(MINE + "/" + id), "{\"title\":\"Only a title again\",\"summary\":\"My own line\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.summary").value("My own line"))
                .andExpect(jsonPath("$.brief").value(""))
                .andExpect(jsonPath("$.platforms", hasSize(0)))
                .andExpect(jsonPath("$.nicheIds", hasSize(0)))
                .andExpect(jsonPath("$.budgetMin").value(nullValue()))
                .andExpect(jsonPath("$.followerMin").value(0));
    }

    @Test
    @DisplayName("PRD C1: a save names each refused field: lengths, unknown values, budgets, niches, dates")
    void validationNamesTheField() throws Exception {
        Account brand = signUp("BRAND");
        Map<String, Object> bad = new LinkedHashMap<>();
        bad.put("title", " ");
        bad.put("summary", "s".repeat(161));
        bad.put("brief", "b".repeat(4001));
        bad.put("requirements", List.of("r".repeat(201)));
        bad.put("platforms", List.of("facebook"));
        bad.put("deliverableTypes", List.of("podcast"));
        bad.put("budgetMin", 0);
        bad.put("budgetMax", 1.5);
        bad.put("nicheIds", List.of("food", "travel", "tech", "music"));
        bad.put("targetCountry", "FR");
        bad.put("followerMin", -1);
        bad.put("applicationDeadline", "20/03/2027");
        bad.put("contentDueDate", "soon");

        for (Map.Entry<String, Object> entry : bad.entrySet()) {
            refused(brand, body(Map.of(entry.getKey(), entry.getValue())), entry.getKey());
        }
        refused(brand, body(Map.of("title", "t".repeat(121))), "title");
        refused(brand, body(Map.of("requirements", List.of("1", "2", "3", "4", "5", "6", "7", "8", "9", "10", "11"))), "requirements");
        refused(brand, body(Map.of("platforms", List.of("tiktok"), "deliverableTypes", List.of("reel"))), "deliverableTypes");
        refused(brand, body(Map.of("budgetMin", 500_000, "budgetMax", 400_000)), "budgetMax");
        refused(brand, body(Map.of("budgetMax", 1_000_000_001L)), "budgetMax");
        refused(brand, body(Map.of("nicheIds", List.of("knitting"))), "nicheIds");
        refused(brand, body(Map.of("contentDueDate", TODAY.plusDays(9).toString())), "contentDueDate");

        send(brand, post(MINE), json.writeValueAsString(bad))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("validation_failed"))
                .andExpect(jsonPath("$.fields.length()").value(bad.size()));
        mvc.perform(get(MINE).header(HttpHeaders.AUTHORIZATION, brand.auth()))
                .andExpect(jsonPath("$.countsByState.all").value(0));
    }

    @Test
    @DisplayName("FR-08: a draft can be deleted; an open campaign cannot")
    void deleteOnlyADraft() throws Exception {
        Account brand = approved();
        String draft = create(brand, body(Map.of()));
        String open = published(brand);

        mvc.perform(delete(MINE + "/" + draft).header(HttpHeaders.AUTHORIZATION, brand.auth()))
                .andExpect(status().isNoContent());
        mvc.perform(get("/api/v1/campaigns/" + draft).header(HttpHeaders.AUTHORIZATION, brand.auth()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("campaign_not_found"));
        mvc.perform(delete(MINE + "/" + open).header(HttpHeaders.AUTHORIZATION, brand.auth()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("invalid_state"));
    }

    @Test
    @DisplayName("FR-02: publishing needs a verified email and an approved, active account; a brand profile left empty is fine")
    void publishGoesThroughTheGate() throws Exception {
        Account brand = signUp("BRAND");
        String id = create(brand, body(Map.of()));

        publish(brand, id).andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("email_unverified"));
        asSystem("update users set email_verified_at = now() where id = ?::uuid", brand.id());
        publish(brand, id).andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("review_pending"));
        asSystem("update users set review_status = 'REJECTED' where id = ?::uuid", brand.id());
        publish(brand, id).andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("review_rejected"));
        asSystem("update users set review_status = 'APPROVED', status = 'SUSPENDED' where id = ?::uuid", brand.id());
        publish(brand, id).andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("account_suspended"));
        assertThat(audit(id)).isEmpty();

        asSystem("update users set status = 'ACTIVE' where id = ?::uuid", brand.id());
        publish(brand, id)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.state").value("open"))
                .andExpect(jsonPath("$.publishedAt").isNotEmpty());
        publish(brand, id).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("invalid_state"));

        assertThat(audit(id)).extracting(AuditLog::getAction, AuditLog::getFromState, AuditLog::getToState, AuditLog::getActorId)
                .containsExactly(tuple("published", "DRAFT", "OPEN", UUID.fromString(brand.id())));
    }

    @Test
    @DisplayName("PRD C1, FR-08: publishing names every missing or invalid field, and each one on its own")
    void publishNeedsEveryField() throws Exception {
        Account brand = approved();

        String bare = create(brand, "{\"title\":\"Only a title\"}");
        publish(brand, bare)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("validation_failed"))
                .andExpect(jsonPath("$.fields.length()").value(8))
                .andExpect(jsonPath("$.fields.brief").isNotEmpty())
                .andExpect(jsonPath("$.fields.platforms").isNotEmpty())
                .andExpect(jsonPath("$.fields.deliverableTypes").isNotEmpty())
                .andExpect(jsonPath("$.fields.budgetMin").isNotEmpty())
                .andExpect(jsonPath("$.fields.budgetMax").isNotEmpty())
                .andExpect(jsonPath("$.fields.nicheIds").isNotEmpty())
                .andExpect(jsonPath("$.fields.applicationDeadline").isNotEmpty())
                .andExpect(jsonPath("$.fields.contentDueDate").isNotEmpty());

        Map<String, Object> gaps = new LinkedHashMap<>();
        gaps.put("brief", "");
        gaps.put("platforms", List.of());
        gaps.put("deliverableTypes", List.of());
        gaps.put("budgetMin", null);
        gaps.put("budgetMax", null);
        gaps.put("nicheIds", List.of());
        gaps.put("applicationDeadline", null);
        gaps.put("contentDueDate", null);
        for (Map.Entry<String, Object> gap : gaps.entrySet()) {
            Map<String, Object> change = new LinkedHashMap<>();
            change.put(gap.getKey(), gap.getValue());
            String id = create(brand, body(change));
            publish(brand, id)
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("validation_failed"))
                    .andExpect(jsonPath("$.fields.length()").value(1))
                    .andExpect(jsonPath("$.fields." + gap.getKey()).isNotEmpty());
        }

        String yesterday = TODAY.minusDays(1).toString();
        String late = create(brand, body(Map.of("applicationDeadline", yesterday)));
        publish(brand, late)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields.length()").value(1))
                .andExpect(jsonPath("$.fields.applicationDeadline").isNotEmpty());

        String lastDay = create(brand, body(Map.of("applicationDeadline", TODAY.toString(), "contentDueDate", TODAY.toString())));
        publish(brand, lastDay).andExpect(status().isOk()).andExpect(jsonPath("$.state").value("open"));
    }

    @Test
    @DisplayName("PRD C1: an open campaign changes only its text and moves its dates later; its terms are locked")
    void openCampaignEditRules() throws Exception {
        Account brand = approved();
        String id = published(brand);
        String later = TODAY.plusDays(12).toString();

        send(brand, put(MINE + "/" + id), body(Map.of("title", "New title", "summary", "New line", "brief", "New brief.",
                "requirements", List.of("Three stories"), "applicationDeadline", later)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.state").value("open"))
                .andExpect(jsonPath("$.title").value("New title"))
                .andExpect(jsonPath("$.summary").value("New line"))
                .andExpect(jsonPath("$.brief").value("New brief."))
                .andExpect(jsonPath("$.requirements", contains("Three stories")))
                .andExpect(jsonPath("$.applicationDeadline").value(later))
                .andExpect(jsonPath("$.contentDueDate").value(CONTENT_DUE));

        Map<String, Object> locked = new LinkedHashMap<>();
        locked.put("budgetMin", 250_000);
        locked.put("budgetMax", 500_000);
        locked.put("platforms", List.of("instagram", "tiktok", "youtube"));
        locked.put("deliverableTypes", List.of("reel"));
        locked.put("nicheIds", List.of("food"));
        locked.put("followerMin", 0);
        locked.put("applicationDeadline", DEADLINE);
        locked.put("contentDueDate", TODAY.plusDays(19).toString());
        for (Map.Entry<String, Object> change : locked.entrySet()) {
            Map<String, Object> changes = new LinkedHashMap<>(Map.of("applicationDeadline", later));
            changes.put(change.getKey(), change.getValue());
            send(brand, put(MINE + "/" + id), body(changes))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value("invalid_state"))
                    .andExpect(jsonPath("$.fields.length()").value(1))
                    .andExpect(jsonPath("$.fields." + change.getKey()).isNotEmpty());
        }
        send(brand, put(MINE + "/" + id), body(Map.of("applicationDeadline", later, "brief", " ")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields.brief").isNotEmpty());

        mvc.perform(get("/api/v1/campaigns/" + id).header(HttpHeaders.AUTHORIZATION, brand.auth()))
                .andExpect(jsonPath("$.campaign.budgetMin").value(200000))
                .andExpect(jsonPath("$.campaign.platforms", contains("instagram", "tiktok")))
                .andExpect(jsonPath("$.campaign.applicationDeadline").value(later));

        close(brand, id).andExpect(status().isOk());
        send(brand, put(MINE + "/" + id), body(Map.of("applicationDeadline", later)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("invalid_state"));
    }

    @Test
    @DisplayName("FR-09: the owner closes an open campaign early; a draft or a closed one answers invalid_state")
    void ownerCloses() throws Exception {
        Account brand = approved();
        String draft = create(brand, body(Map.of()));
        String open = published(brand);

        close(brand, draft).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("invalid_state"));
        close(brand, open)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.state").value("closed"))
                .andExpect(jsonPath("$.closedAt").isNotEmpty());
        close(brand, open).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("invalid_state"));
        publish(brand, open).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("invalid_state"));

        assertThat(audit(open)).extracting(AuditLog::getAction, AuditLog::getFromState, AuditLog::getToState, AuditLog::getActorId)
                .containsExactly(tuple("published", "DRAFT", "OPEN", UUID.fromString(brand.id())),
                        tuple("closed", "OPEN", "CLOSED", UUID.fromString(brand.id())));
        assertThat(audit(draft)).isEmpty();

        mvc.perform(get(MINE).header(HttpHeaders.AUTHORIZATION, brand.auth()))
                .andExpect(jsonPath("$.rows[*].campaign.id", contains(open, draft)))
                .andExpect(jsonPath("$.countsByState.draft").value(1))
                .andExpect(jsonPath("$.countsByState.open").value(0))
                .andExpect(jsonPath("$.countsByState.closed").value(1))
                .andExpect(jsonPath("$.countsByState.completed").value(0))
                .andExpect(jsonPath("$.countsByState.all").value(2));
        mvc.perform(get(MINE).param("state", "closed").header(HttpHeaders.AUTHORIZATION, brand.auth()))
                .andExpect(jsonPath("$.rows[*].campaign.id", contains(open)))
                .andExpect(jsonPath("$.countsByState.all").value(2));
        mvc.perform(get(MINE).param("state", "archived").header(HttpHeaders.AUTHORIZATION, brand.auth()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("validation_failed"));
    }

    @Test
    @DisplayName("FR-09: an admin reads any campaign and closes any open one; the audit row names the admin")
    void adminCloses() throws Exception {
        Account brand = approved();
        String draft = create(brand, body(Map.of()));
        String open = published(brand);
        UUID adminId = RlsContext.asSystem(tx, () -> jdbc.queryForObject(
                "insert into users (email, role, display_name, review_status) values (?, 'ADMIN', 'Admin', 'APPROVED') returning id",
                UUID.class, "admin-" + UUID.randomUUID() + "@example.com"));
        String admin = bearer(adminId, "ADMIN");

        mvc.perform(get("/api/v1/campaigns/" + draft).header(HttpHeaders.AUTHORIZATION, admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.campaign.state").value("draft"))
                .andExpect(jsonPath("$.brand.name").value("Campaign brand"))
                .andExpect(jsonPath("$.counts.applicants").value(0));

        adminClose(admin, draft).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("invalid_state"));
        adminClose(admin, UUID.randomUUID().toString())
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("campaign_not_found"));
        adminClose(admin, open)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.state").value("closed"))
                .andExpect(jsonPath("$.closedAt").isNotEmpty());
        adminClose(admin, open).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("invalid_state"));

        assertThat(audit(open)).extracting(AuditLog::getAction, AuditLog::getToState, AuditLog::getActorId)
                .containsExactly(tuple("published", "OPEN", UUID.fromString(brand.id())),
                        tuple("closed_by_admin", "CLOSED", adminId));
        mvc.perform(get(MINE).header(HttpHeaders.AUTHORIZATION, admin)).andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("FR-03: another brand and an anonymous request are refused everywhere; a creator only reads what is open")
    void nonOwnerIsRefusedEverywhere() throws Exception {
        Account brand = approved();
        Account other = approved();
        Account creator = signUp("CREATOR");
        String draft = create(brand, body(Map.of()));
        String open = published(brand);

        for (String id : new String[] {draft, open, UUID.randomUUID().toString(), "not-an-id"}) {
            String one = MINE + "/" + id;
            List<MockHttpServletRequestBuilder> requests = List.of(
                    put(one).contentType(MediaType.APPLICATION_JSON).content(body(Map.of("title", "Taken over"))),
                    delete(one), post(one + "/publish"), post(one + "/close"), get("/api/v1/campaigns/" + id));
            for (MockHttpServletRequestBuilder request : requests) {
                mvc.perform(request.header(HttpHeaders.AUTHORIZATION, other.auth()))
                        .andExpect(status().isNotFound())
                        .andExpect(jsonPath("$.code").value("campaign_not_found"));
            }
            // A creator reads an open campaign (THE-15); a draft stays hidden.
            if (!id.equals(open)) {
                mvc.perform(get("/api/v1/campaigns/" + id).header(HttpHeaders.AUTHORIZATION, creator.auth()))
                        .andExpect(status().isNotFound())
                        .andExpect(jsonPath("$.code").value("campaign_not_found"));
            }
            mvc.perform(post("/api/v1/admin/campaigns/" + id + "/close").header(HttpHeaders.AUTHORIZATION, other.auth()))
                    .andExpect(status().isForbidden());
        }

        String one = MINE + "/" + open;
        List<MockHttpServletRequestBuilder> brandOnly = List.of(get(MINE),
                post(MINE).contentType(MediaType.APPLICATION_JSON).content("{\"title\":\"A creator's campaign\"}"),
                put(one).contentType(MediaType.APPLICATION_JSON).content(body(Map.of())),
                delete(one), post(one + "/publish"), post(one + "/close"));
        for (MockHttpServletRequestBuilder request : brandOnly) {
            mvc.perform(request.header(HttpHeaders.AUTHORIZATION, creator.auth())).andExpect(status().isForbidden());
        }
        mvc.perform(get(MINE)).andExpect(status().isUnauthorized());
        mvc.perform(post(one + "/close")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/campaigns/" + open)).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/v1/admin/campaigns/" + open + "/close")).andExpect(status().isUnauthorized());

        mvc.perform(get(MINE).header(HttpHeaders.AUTHORIZATION, other.auth()))
                .andExpect(jsonPath("$.rows", hasSize(0)))
                .andExpect(jsonPath("$.countsByState.all").value(0));
        mvc.perform(get(MINE).header(HttpHeaders.AUTHORIZATION, brand.auth()))
                .andExpect(jsonPath("$.rows[*].campaign.state", containsInAnyOrder("draft", "open")))
                .andExpect(jsonPath("$.rows[*].campaign.title", containsInAnyOrder("Eid sweets box", "Eid sweets box")));
    }

    private void refused(Account brand, String body, String field) throws Exception {
        send(brand, post(MINE), body)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("validation_failed"))
                .andExpect(jsonPath("$.fields.length()").value(1))
                .andExpect(jsonPath("$.fields." + field).isNotEmpty());
    }

    /** A campaign with every C1 field, with {@code changes} on top. */
    private String body(Map<String, Object> changes) {
        Map<String, Object> fields = new LinkedHashMap<>();
        fields.put("title", "Eid sweets box");
        fields.put("brief", "Open the box on camera. Show every piece.");
        fields.put("requirements", List.of("One reel", " ", "Two stories"));
        fields.put("platforms", List.of("tiktok", "instagram"));
        fields.put("deliverableTypes", List.of("video", "reel", "story"));
        fields.put("budgetMin", 200_000);
        fields.put("budgetMax", 400_000);
        fields.put("nicheIds", List.of("food", "travel"));
        fields.put("targetCountry", "IQ");
        fields.put("followerMin", 10_000);
        fields.put("applicationDeadline", DEADLINE);
        fields.put("contentDueDate", CONTENT_DUE);
        fields.putAll(changes);
        return json.writeValueAsString(fields);
    }

    private String create(Account brand, String body) throws Exception {
        MvcResult result = send(brand, post(MINE), body).andExpect(status().isCreated()).andReturn();
        return JsonPath.read(result.getResponse().getContentAsString(), "$.id");
    }

    private String published(Account brand) throws Exception {
        String id = create(brand, body(Map.of()));
        publish(brand, id).andExpect(status().isOk());
        return id;
    }

    private ResultActions publish(Account brand, String id) throws Exception {
        return mvc.perform(post(MINE + "/" + id + "/publish").header(HttpHeaders.AUTHORIZATION, brand.auth()));
    }

    private ResultActions close(Account brand, String id) throws Exception {
        return mvc.perform(post(MINE + "/" + id + "/close").header(HttpHeaders.AUTHORIZATION, brand.auth()));
    }

    private ResultActions adminClose(String admin, String id) throws Exception {
        return mvc.perform(post("/api/v1/admin/campaigns/" + id + "/close").header(HttpHeaders.AUTHORIZATION, admin)
                .contentType(MediaType.APPLICATION_JSON).content("{\"note\":\"Closed by the Wasla team.\"}"));
    }

    private ResultActions send(Account account, MockHttpServletRequestBuilder request, String body) throws Exception {
        return mvc.perform(request.header(HttpHeaders.AUTHORIZATION, account.auth())
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private List<AuditLog> audit(String campaignId) {
        return RlsContext.asSystem(tx,
                () -> auditRows.findByEntityTypeAndEntityIdOrderByCreatedAtAsc("campaign", UUID.fromString(campaignId)));
    }

    private String profileId(Account brand) {
        return RlsContext.asSystem(tx, () -> jdbc.queryForObject(
                "select id::text from brand_profiles where user_id = ?::uuid", String.class, brand.id()));
    }

    private Account approved() throws Exception {
        Account brand = signUp("BRAND");
        asSystem("update users set email_verified_at = now(), review_status = 'APPROVED' where id = ?::uuid", brand.id());
        return brand;
    }

    private void asSystem(String sql, Object... args) {
        RlsContext.asSystem(tx, () -> jdbc.update(sql, args));
    }

    private Account signUp(String role) throws Exception {
        MvcResult result = mvc.perform(Signups.signup("""
                        {"email":"%s","password":"correct horse battery","role":"%s","displayName":"Campaign %s","locale":"en"}
                        """.formatted("campaign-" + UUID.randomUUID() + "@example.com", role, role.toLowerCase()))
                        .with(fromNewAddress()))
                .andExpect(status().isCreated()).andReturn();
        String body = result.getResponse().getContentAsString();
        return new Account(JsonPath.read(body, "$.user.id"), "Bearer " + JsonPath.read(body, "$.accessToken"));
    }

    private static RequestPostProcessor fromNewAddress() {
        int n = IP.getAndIncrement();
        return request -> {
            request.setRemoteAddr("10.84.%d.%d".formatted((n >> 8) & 255, n & 255));
            return request;
        };
    }

    private String bearer(UUID userId, String role) {
        Instant now = Instant.now();
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .subject(userId.toString())
                .claim("role", role)
                .issuedAt(now)
                .expiresAt(now.plusSeconds(300))
                .build();
        return "Bearer " + jwtEncoder.encode(
                JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims)).getTokenValue();
    }
}
