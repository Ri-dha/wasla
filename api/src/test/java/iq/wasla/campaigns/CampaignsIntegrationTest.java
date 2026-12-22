package iq.wasla.campaigns;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import com.jayway.jsonpath.JsonPath;

import iq.wasla.IntegrationTest;
import iq.wasla.Signups;
import iq.wasla.accounts.AccountMailer;
import iq.wasla.common.rls.RlsContext;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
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
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.support.TransactionTemplate;

/** Real accounts and campaigns in any state, with a clock a test can set, for the creator's side of campaigns. */
@AutoConfigureMockMvc
@Import(TestClock.Config.class)
public abstract class CampaignsIntegrationTest extends IntegrationTest {

    protected static final LocalDate TODAY = LocalDate.now(CampaignRules.BAGHDAD);
    private static final AtomicInteger IP = new AtomicInteger(1);

    @Autowired
    protected MockMvc mvc;

    @MockitoBean
    protected AccountMailer mailer;

    @Autowired
    protected JwtEncoder jwtEncoder;

    @Autowired
    protected JdbcTemplate jdbc;

    @Autowired
    protected TransactionTemplate tx;

    public record Account(String id, String auth) {
    }

    /** A campaign as it is stored; the defaults make an open Instagram reel campaign that closes in 10 days. */
    public static final class Spec {
        public String title = "Eid sweets box";
        public String summary = "Open the box on camera.";
        public String brief = "Open the box on camera. Show every piece.";
        public long budgetMin = 200_000;
        public long budgetMax = 400_000;
        public String country = "IQ";
        public long followerMin = 0;
        public LocalDate deadline = TODAY.plusDays(10);
        public String state = "OPEN";
        public Instant publishedAt = Instant.now();
        public List<String> platforms = List.of("INSTAGRAM");
        public List<String> types = List.of("REEL");
        public List<String> niches = List.of("food");
    }

    // Other test classes leave open campaigns behind; browsing must see only this test's own.
    @BeforeEach
    protected void closeCampaignsOfOtherTests() {
        asSystem("update campaigns set state = 'CLOSED', closed_at = now() where state = 'OPEN'");
    }

    @AfterEach
    protected void realTimeAgain() {
        TestClock.reset();
    }

    protected Account signUp(String role, String name) throws Exception {
        MvcResult result = mvc.perform(Signups.signup("""
                        {"email":"%s","password":"correct horse battery","role":"%s","displayName":"%s","locale":"en"}
                        """.formatted("apply-" + UUID.randomUUID() + "@example.com", role, name)).with(fromNewAddress()))
                .andExpect(status().isCreated()).andReturn();
        String body = result.getResponse().getContentAsString();
        return new Account(JsonPath.read(body, "$.user.id"), "Bearer " + JsonPath.read(body, "$.accessToken"));
    }

    /** Verified email and an approved document: the account passes the gate (FR-02). */
    protected Account approved(String role, String name) throws Exception {
        Account account = signUp(role, name);
        asSystem("update users set email_verified_at = now(), review_status = 'APPROVED' where id = ?::uuid", account.id());
        return account;
    }

    protected String campaign(Account brand, Spec spec) {
        return RlsContext.asSystem(tx, () -> {
            UUID id = jdbc.queryForObject("""
                    insert into campaigns (brand_profile_id, title, summary, brief, budget_min, budget_max, target_country,
                                           follower_min, application_deadline, content_due_date)
                    select id, ?, ?, ?, ?, ?, ?, ?, ?, ? from brand_profiles where user_id = ?::uuid returning id
                    """, UUID.class, spec.title, spec.summary, spec.brief, spec.budgetMin, spec.budgetMax, spec.country,
                    spec.followerMin, spec.deadline, spec.deadline.plusDays(10), brand.id());
            spec.platforms.forEach(platform -> jdbc.update(
                    "insert into campaign_platforms (campaign_id, platform) values (?, ?)", id, platform));
            spec.types.forEach(type -> jdbc.update(
                    "insert into campaign_deliverable_types (campaign_id, deliverable_type) values (?, ?)", id, type));
            for (int i = 0; i < spec.niches.size(); i++) {
                jdbc.update("insert into campaign_niches (campaign_id, position, niche_id) values (?, ?, ?)",
                        id, i, spec.niches.get(i));
            }
            if (!spec.state.equals("DRAFT")) {
                jdbc.update("update campaigns set state = 'OPEN', published_at = ? where id = ?",
                        java.sql.Timestamp.from(spec.publishedAt), id);
            }
            if (spec.state.equals("CLOSED")) {
                jdbc.update("update campaigns set state = 'CLOSED', closed_at = now() where id = ?", id);
            }
            return id.toString();
        });
    }

    protected ResultActions apply(Account creator, String campaignId, String body) throws Exception {
        return mvc.perform(post("/api/v1/campaigns/" + campaignId + "/applications")
                .header(HttpHeaders.AUTHORIZATION, creator.auth()).contentType(MediaType.APPLICATION_JSON).content(body));
    }

    protected String applied(Account creator, String campaignId) throws Exception {
        MvcResult result = apply(creator, campaignId, "{\"pitch\":\"I film food every week.\",\"proposedPrice\":250000}")
                .andExpect(status().isCreated()).andReturn();
        return JsonPath.read(result.getResponse().getContentAsString(), "$.id");
    }

    protected String applied(Account creator, String campaignId, long price) throws Exception {
        MvcResult result = apply(creator, campaignId, "{\"pitch\":\"I film food every week.\",\"proposedPrice\":" + price + "}")
                .andExpect(status().isCreated()).andReturn();
        return JsonPath.read(result.getResponse().getContentAsString(), "$.id");
    }

    /** The brand's applicant list; {@code query} is name, value, name, value. */
    protected ResultActions applicants(Account account, String campaignId, String... query) throws Exception {
        var request = get("/api/v1/me/campaigns/" + campaignId + "/applications")
                .header(HttpHeaders.AUTHORIZATION, account.auth());
        for (int i = 0; i < query.length; i += 2) {
            request.param(query[i], query[i + 1]);
        }
        return mvc.perform(request);
    }

    /** {@code move} is shortlist, unshortlist, accept or reject. */
    protected ResultActions decide(Account account, String applicationId, String move) throws Exception {
        return mvc.perform(post("/api/v1/me/applications/" + applicationId + "/" + move)
                .header(HttpHeaders.AUTHORIZATION, account.auth()));
    }

    protected ResultActions withdraw(Account creator, String applicationId) throws Exception {
        return mvc.perform(post("/api/v1/me/applications/" + applicationId + "/withdraw")
                .header(HttpHeaders.AUTHORIZATION, creator.auth()));
    }

    protected ResultActions detail(Account account, String campaignId) throws Exception {
        return mvc.perform(get("/api/v1/campaigns/" + campaignId).header(HttpHeaders.AUTHORIZATION, account.auth()));
    }

    protected String creatorProfileId(Account creator) {
        return RlsContext.asSystem(tx, () -> jdbc.queryForObject(
                "select id::text from creator_profiles where user_id = ?::uuid", String.class, creator.id()));
    }

    protected String brandProfileId(Account brand) {
        return RlsContext.asSystem(tx, () -> jdbc.queryForObject(
                "select id::text from brand_profiles where user_id = ?::uuid", String.class, brand.id()));
    }

    protected String adminAuth() {
        UUID id = RlsContext.asSystem(tx, () -> jdbc.queryForObject(
                "insert into users (email, role, display_name, review_status) values (?, 'ADMIN', 'Admin', 'APPROVED') returning id",
                UUID.class, "admin-" + UUID.randomUUID() + "@example.com"));
        Instant now = Instant.now();
        JwtClaimsSet claims = JwtClaimsSet.builder().subject(id.toString()).claim("role", "ADMIN")
                .issuedAt(now).expiresAt(now.plusSeconds(300)).build();
        return "Bearer " + jwtEncoder.encode(
                JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims)).getTokenValue();
    }

    protected void asSystem(String sql, Object... args) {
        RlsContext.asSystem(tx, () -> jdbc.update(sql, args));
    }

    private static RequestPostProcessor fromNewAddress() {
        int n = IP.getAndIncrement();
        return request -> {
            request.setRemoteAddr("10.77.%d.%d".formatted((n >> 8) & 255, n & 255));
            return request;
        };
    }
}
