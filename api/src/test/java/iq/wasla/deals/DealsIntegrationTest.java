package iq.wasla.deals;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.UUID;

import com.jayway.jsonpath.JsonPath;

import iq.wasla.campaigns.CampaignsIntegrationTest;
import iq.wasla.common.audit.AuditLog;
import iq.wasla.common.audit.AuditLogRepository;
import iq.wasla.common.rls.RlsContext;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.ResultActions;

/** Real accounts, campaigns and accepted applications, for the deal endpoints. */
public abstract class DealsIntegrationTest extends CampaignsIntegrationTest {

    @Autowired
    protected AuditLogRepository auditRows;

    @Autowired
    protected iq.wasla.stats.PostReads postReads;

    /** A brand accepts a creator's application; returns the deal's id. */
    protected String dealBetween(Account brand, Account creator, String campaignId, long price) throws Exception {
        String application = applied(creator, campaignId, price);
        return JsonPath.read(decide(brand, application, "accept").andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(), "$.dealId");
    }

    protected String dealBetween(Account brand, Account creator) throws Exception {
        return dealBetween(brand, creator, campaign(brand, new Spec()), 250_000);
    }

    protected ResultActions deal(Account account, String dealId) throws Exception {
        return mvc.perform(get("/api/v1/deals/" + dealId).header(HttpHeaders.AUTHORIZATION, account.auth()));
    }

    protected ResultActions versions(Account account, String dealId) throws Exception {
        return mvc.perform(get("/api/v1/deals/" + dealId + "/terms").header(HttpHeaders.AUTHORIZATION, account.auth()));
    }

    protected ResultActions edit(Account account, String dealId, String body) throws Exception {
        return mvc.perform(post("/api/v1/deals/" + dealId + "/terms").header(HttpHeaders.AUTHORIZATION, account.auth())
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    protected ResultActions accept(Account account, String dealId, int version) throws Exception {
        return mvc.perform(post("/api/v1/deals/" + dealId + "/terms/" + version + "/accept")
                .header(HttpHeaders.AUTHORIZATION, account.auth()));
    }

    protected ResultActions cancel(Account account, String dealId) throws Exception {
        return mvc.perform(post("/api/v1/deals/" + dealId + "/cancel").header(HttpHeaders.AUTHORIZATION, account.auth()));
    }

    protected ResultActions myDeals(Account account, String... tab) throws Exception {
        var request = get("/api/v1/me/deals").header(HttpHeaders.AUTHORIZATION, account.auth());
        return mvc.perform(tab.length == 0 ? request : request.param("tab", tab[0]));
    }

    /** Both sides accept version 1, so the deal is active. */
    protected void lock(Account brand, Account creator, String dealId) throws Exception {
        accept(brand, dealId, 1).andExpect(status().isOk());
        accept(creator, dealId, 1).andExpect(status().isOk()).andExpect(jsonPath("$.deal.state").value("active"));
    }

    /** Terms a party might send: one reel and two payments that add up to the price. */
    protected static String terms(long price) {
        return terms(price, TODAY.plusDays(20).toString(), 2, "paid_ads_3m");
    }

    protected static String terms(long price, String dueDate, int revisions, String usageRights) {
        long first = price / 2;
        return """
                {"deliverables":[{"title":"Unboxing reel","type":"reel","platform":"instagram","dueDate":"%s"}],
                 "price":%d,"revisions":%d,"usageRights":"%s",
                 "payments":[{"trigger":"on_start","amount":%d,"dueDate":"%s"},{"trigger":"after_approval","amount":%d,"dueDate":"%s"}]}
                """.formatted(dueDate, price, revisions, usageRights, first, TODAY.plusDays(3), price - first, TODAY.plusDays(27));
    }

    /** A deal both sides have accepted: active, with one Instagram reel due in 20 days and one revision. */
    protected String activeDeal(Account brand, Account creator) throws Exception {
        String dealId = dealBetween(brand, creator);
        lock(brand, creator, dealId);
        return dealId;
    }

    /** The deal's deliverable at {@code position}, 1-based. */
    protected String deliverable(String dealId, int position) {
        return one("select id::text from deliverables where deal_id = ?::uuid and position = ?", String.class, dealId, position);
    }

    protected String deliverableState(String deliverableId) {
        return one("select state from deliverables where id = ?::uuid", String.class, deliverableId);
    }

    protected static final String REEL_LINK = "https://www.instagram.com/reel/C8abc/";

    protected ResultActions submit(Account account, String deliverableId, String postUrl, String screenshotFileId) throws Exception {
        return act(account, deliverableId, "submit", "{\"postUrl\":%s,\"screenshotFileId\":%s}".formatted(
                postUrl == null ? null : '"' + postUrl + '"', screenshotFileId == null ? null : '"' + screenshotFileId + '"'));
    }

    protected ResultActions submit(Account account, String deliverableId) throws Exception {
        return submit(account, deliverableId, REEL_LINK, null);
    }

    /** Also waits for the read of the post that follows an approval, so a test never races it. */
    protected ResultActions approve(Account account, String deliverableId) throws Exception {
        ResultActions result = act(account, deliverableId, "approve", null);
        awaitPostReads();
        return result;
    }

    protected void awaitPostReads() throws InterruptedException {
        long giveUp = System.nanoTime() + java.time.Duration.ofSeconds(20).toNanos();
        while (!postReads.idle()) {
            if (System.nanoTime() > giveUp) {
                throw new IllegalStateException("A post read started by an approval did not finish");
            }
            Thread.sleep(10);
        }
    }

    protected ResultActions requestChanges(Account account, String deliverableId, String note) throws Exception {
        return act(account, deliverableId, "request-changes", note == null ? "{}" : "{\"note\":\"" + note + "\"}");
    }

    private ResultActions act(Account account, String deliverableId, String move, String body) throws Exception {
        var request = post("/api/v1/deliverables/" + deliverableId + "/" + move).header(HttpHeaders.AUTHORIZATION, account.auth());
        return mvc.perform(body == null ? request : request.contentType(MediaType.APPLICATION_JSON).content(body));
    }

    /** The deal's payment at {@code sequence}, 1-based. */
    protected String payment(String dealId, int sequence) {
        return one("select id::text from payments where deal_id = ?::uuid and sequence = ?", String.class, dealId, sequence);
    }

    protected String paymentState(String paymentId) {
        return one("select state from payments where id = ?::uuid", String.class, paymentId);
    }

    protected ResultActions markPaid(Account account, String paymentId, String reference, String receiptFileId) throws Exception {
        return pay(account, paymentId, "mark-paid", "{\"reference\":%s,\"receiptFileId\":%s}".formatted(
                reference == null ? null : '"' + reference + '"', receiptFileId == null ? null : '"' + receiptFileId + '"'));
    }

    protected ResultActions markPaid(Account account, String paymentId) throws Exception {
        return pay(account, paymentId, "mark-paid", null);
    }

    protected ResultActions unmark(Account account, String paymentId) throws Exception {
        return pay(account, paymentId, "unmark", null);
    }

    protected ResultActions confirm(Account account, String paymentId) throws Exception {
        return pay(account, paymentId, "confirm", null);
    }

    protected ResultActions notReceived(Account account, String paymentId, String note) throws Exception {
        return pay(account, paymentId, "not-received", note == null ? "{}" : "{\"note\":\"" + note + "\"}");
    }

    private ResultActions pay(Account account, String paymentId, String move, String body) throws Exception {
        var request = post("/api/v1/payments/" + paymentId + "/" + move).header(HttpHeaders.AUTHORIZATION, account.auth());
        return mvc.perform(body == null ? request : request.contentType(MediaType.APPLICATION_JSON).content(body));
    }

    protected ResultActions payments(Account account, String... state) throws Exception {
        var request = get("/api/v1/me/payments").header(HttpHeaders.AUTHORIZATION, account.auth());
        return mvc.perform(state.length == 0 ? request : request.param("state", state[0]));
    }

    /** The brand marks the payment paid and the creator confirms it. */
    protected void pay(Account brand, Account creator, String paymentId) throws Exception {
        markPaid(brand, paymentId).andExpect(status().isOk());
        confirm(creator, paymentId).andExpect(status().isOk());
    }

    /** The creator submits the deal's only deliverable and the brand approves it. */
    protected void deliver(Account brand, Account creator, String dealId) throws Exception {
        String id = deliverable(dealId, 1);
        submit(creator, id).andExpect(status().isOk());
        approve(brand, id).andExpect(status().isOk());
    }

    /** Everything approved and confirmed: the deal completes. */
    protected void finish(Account brand, Account creator, String dealId) throws Exception {
        deliver(brand, creator, dealId);
        pay(brand, creator, payment(dealId, 1));
        pay(brand, creator, payment(dealId, 2));
    }

    protected String campaignState(String campaignId) {
        return one("select state from campaigns where id = ?::uuid", String.class, campaignId);
    }

    protected static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n', 0, 0, 0, 13, 'I', 'H', 'D', 'R'};

    protected ResultActions upload(Account account, byte[] bytes, String purpose) throws Exception {
        return mvc.perform(multipart("/api/v1/files").file(new MockMultipartFile("file", "shot.png", "image/png", bytes))
                .param("purpose", purpose).header(HttpHeaders.AUTHORIZATION, account.auth()));
    }

    /** The id of a PNG the account uploaded for {@code purpose}. */
    protected String uploaded(Account account, String purpose) throws Exception {
        return JsonPath.read(upload(account, PNG, purpose).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString(), "$.id");
    }

    protected ResultActions file(Account account, String fileId) throws Exception {
        return mvc.perform(get("/api/v1/files/" + fileId).header(HttpHeaders.AUTHORIZATION, account.auth()));
    }

    /** The deal's thread; {@code query} is name, value, name, value. */
    protected ResultActions messages(Account account, String dealId, String... query) throws Exception {
        var request = get("/api/v1/deals/" + dealId + "/messages").header(HttpHeaders.AUTHORIZATION, account.auth());
        for (int i = 0; i < query.length; i += 2) {
            request.param(query[i], query[i + 1]);
        }
        return mvc.perform(request);
    }

    protected ResultActions send(Account account, String dealId, String body, String... fileIds) throws Exception {
        String files = java.util.Arrays.stream(fileIds).map(id -> '"' + id + '"').collect(java.util.stream.Collectors.joining(","));
        return mvc.perform(post("/api/v1/deals/" + dealId + "/messages").header(HttpHeaders.AUTHORIZATION, account.auth())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"body\":%s,\"attachmentFileIds\":[%s]}".formatted(body == null ? null : '"' + body + '"', files)));
    }

    /** The id of the message the account sent. */
    protected String sent(Account account, String dealId, String body, String... fileIds) throws Exception {
        return JsonPath.read(send(account, dealId, body, fileIds).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString(), "$.id");
    }

    protected ResultActions unreadMessages(Account account) throws Exception {
        return mvc.perform(get("/api/v1/me/unread-messages").header(HttpHeaders.AUTHORIZATION, account.auth()));
    }

    /** The events of the deal's system lines, oldest first, as {@code account} reads them. */
    protected List<String> systemEvents(Account account, String dealId) throws Exception {
        return JsonPath.read(messages(account, dealId, "limit", "100").andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(), "$.messages[?(@.kind == 'system')].system.event");
    }

    protected static final String REASON = "The reel was posted without the product in it.";

    protected ResultActions raiseDispute(Account account, String dealId, String reason) throws Exception {
        return mvc.perform(post("/api/v1/deals/" + dealId + "/dispute").header(HttpHeaders.AUTHORIZATION, account.auth())
                .contentType(MediaType.APPLICATION_JSON)
                .content(reason == null ? "{}" : "{\"reason\":\"" + reason + "\"}"));
    }

    protected ResultActions withdrawDispute(Account account, String dealId) throws Exception {
        return mvc.perform(post("/api/v1/deals/" + dealId + "/dispute/withdraw").header(HttpHeaders.AUTHORIZATION, account.auth()));
    }

    /** {@code outcome} is return_to_active, complete or cancel. */
    protected ResultActions settle(Account admin, String dealId, String outcome, String note) throws Exception {
        return mvc.perform(post("/api/v1/admin/deals/" + dealId + "/settle").header(HttpHeaders.AUTHORIZATION, admin.auth())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"outcome\":%s,\"note\":%s}".formatted(outcome == null ? null : '"' + outcome + '"',
                        note == null ? null : '"' + note + '"')));
    }

    /** A new admin, named as given. */
    protected Account admin(String name) {
        UUID id = RlsContext.asSystem(tx, () -> jdbc.queryForObject(
                "insert into users (email, role, display_name, review_status) values (?, 'ADMIN', ?, 'APPROVED') returning id",
                UUID.class, "admin-" + UUID.randomUUID() + "@example.com", name));
        java.time.Instant now = java.time.Instant.now();
        var claims = org.springframework.security.oauth2.jwt.JwtClaimsSet.builder().subject(id.toString()).claim("role", "ADMIN")
                .issuedAt(now).expiresAt(now.plusSeconds(300)).build();
        return new Account(id.toString(), "Bearer " + jwtEncoder.encode(org.springframework.security.oauth2.jwt.JwtEncoderParameters.from(
                org.springframework.security.oauth2.jwt.JwsHeader.with(org.springframework.security.oauth2.jose.jws.MacAlgorithm.HS256).build(),
                claims)).getTokenValue());
    }

    protected ResultActions adminGet(Account account, String path, String... query) throws Exception {
        var request = get("/api/v1/admin/" + path).header(HttpHeaders.AUTHORIZATION, account.auth());
        for (int i = 0; i < query.length; i += 2) {
            request.param(query[i], query[i + 1]);
        }
        return mvc.perform(request);
    }

    /** The deal's disputes as rows of reason, state before, outcome and note, oldest first. */
    protected List<org.assertj.core.groups.Tuple> disputes(String dealId) {
        return RlsContext.asSystem(tx, () -> jdbc.query(
                "select reason, state_before, outcome, note from deal_disputes where deal_id = ?::uuid order by raised_at",
                (row, n) -> new org.assertj.core.groups.Tuple(row.getString(1), row.getString(2), row.getString(3), row.getString(4)),
                dealId));
    }

    /** The kinds of the notices {@code userId} has about the deal, oldest first. */
    protected List<String> noticeKinds(String userId, String dealId) {
        return RlsContext.asSystem(tx, () -> jdbc.queryForList(
                "select kind from notifications where user_id = ?::uuid and deal_id = ?::uuid order by event_at, created_at",
                String.class, userId, dealId));
    }

    protected static void refused(ResultActions result, int status, String code) throws Exception {
        result.andExpect(status().is(status)).andExpect(jsonPath("$.code").value(code));
    }

    protected String dealState(String dealId) {
        return RlsContext.asSystem(tx, () -> jdbc.queryForObject(
                "select state from deals where id = ?::uuid", String.class, dealId));
    }

    protected <T> T one(String sql, Class<T> type, Object... args) {
        return RlsContext.asSystem(tx, () -> jdbc.queryForObject(sql, type, args));
    }

    protected List<AuditLog> audit(String entityType, String entityId) {
        return RlsContext.asSystem(tx,
                () -> auditRows.findByEntityTypeAndEntityIdOrderByCreatedAtAsc(entityType, UUID.fromString(entityId)));
    }
}
