package iq.wasla.deals;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.jayway.jsonpath.JsonPath;

import iq.wasla.common.audit.AuditLog;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;

/** PRD D6, FR-03, FR-23, NFR-05: sending and reading a deal's thread (THE-21 M-02). */
class MessageThreadIT extends DealsIntegrationTest {

    static final byte[] PDF = "%PDF-1.7 brief".getBytes();
    static final byte[] GIF = "GIF89a not accepted".getBytes();

    @Autowired
    DealBackfill backfill;

    @Test
    @DisplayName("FR-23: the thread of a deal from an application opens with the creator's pitch and proposed price, for both sides")
    void opensWithThePitch() throws Exception {
        Account brand = approved("BRAND", "Zain Cafe");
        Account creator = approved("CREATOR", "Ali Eats");
        String dealId = dealBetween(brand, creator);

        for (Account reader : new Account[] {brand, creator}) {
            messages(reader, dealId).andExpect(status().isOk())
                    .andExpect(jsonPath("$.messages", hasSize(1)))
                    .andExpect(jsonPath("$.hasMore").value(false))
                    .andExpect(jsonPath("$.messages[0].kind").value("system"))
                    .andExpect(jsonPath("$.messages[0].dealId").value(dealId))
                    .andExpect(jsonPath("$.messages[0].body").value(""))
                    .andExpect(jsonPath("$.messages[0].attachments", empty()))
                    .andExpect(jsonPath("$.messages[0].authorUserId").value(nullValue()))
                    .andExpect(jsonPath("$.messages[0].authorParty").value("creator"))
                    .andExpect(jsonPath("$.messages[0].authorName").value("Ali Eats"))
                    .andExpect(jsonPath("$.messages[0].system.event").value("deal_created"))
                    .andExpect(jsonPath("$.messages[0].system.params.source").value("application"))
                    .andExpect(jsonPath("$.messages[0].system.params.actor").value("Ali Eats"))
                    .andExpect(jsonPath("$.messages[0].system.params.amount").value(250_000))
                    .andExpect(jsonPath("$.messages[0].system.params.pitch").value("I film food every week."));
        }
        deal(brand, dealId).andExpect(jsonPath("$.can.sendMessage").value(true));
        deal(new Account("", adminAuth()), dealId).andExpect(jsonPath("$.can.sendMessage").value(false));
    }

    @Test
    @DisplayName("FR-23, FR-14: the thread of a deal from an invitation opens with the creator's acceptance and price, and no pitch")
    void opensWithTheAcceptedInvitation() throws Exception {
        Account brand = approved("BRAND", "Zain Cafe");
        Account creator = approved("CREATOR", "Ali Eats");
        String invitation = JsonPath.read(mvc.perform(post("/api/v1/me/campaigns/" + campaign(brand, new Spec()) + "/invitations")
                        .header(HttpHeaders.AUTHORIZATION, brand.auth()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"creatorId\":\"" + creatorProfileId(creator) + "\"}"))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.id");
        String dealId = JsonPath.read(mvc.perform(post("/api/v1/me/applications/" + invitation + "/accept-invitation")
                        .header(HttpHeaders.AUTHORIZATION, creator.auth()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"proposedPrice\":350000}"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(), "$.dealId");

        messages(brand, dealId).andExpect(status().isOk())
                .andExpect(jsonPath("$.messages", hasSize(1)))
                .andExpect(jsonPath("$.messages[0].system.event").value("deal_created"))
                .andExpect(jsonPath("$.messages[0].system.params.source").value("invitation"))
                .andExpect(jsonPath("$.messages[0].system.params.actor").value("Ali Eats"))
                .andExpect(jsonPath("$.messages[0].system.params.amount").value(350_000))
                .andExpect(jsonPath("$.messages[0].system.params.pitch").doesNotExist());
    }

    @Test
    @DisplayName("FR-23: a deal opened before threads existed gets its opening line at start-up, dated when the deal was created, once")
    void existingDealGetsItsOpeningLine() throws Exception {
        Account brand = approved("BRAND", "Zain Cafe");
        Account creator = approved("CREATOR", "Ali Eats");
        String dealId = dealBetween(brand, creator);
        asSystem("update deals set created_at = now() - interval '9 days' where id = ?::uuid", dealId);
        asOwner("delete from messages where deal_id = '" + UUID.fromString(dealId) + "'");
        messages(brand, dealId).andExpect(jsonPath("$.messages", empty()));

        assertThat(backfill.backfillOpeningLines()).isPositive();
        assertThat(backfill.backfillOpeningLines()).isZero();

        messages(creator, dealId).andExpect(jsonPath("$.messages", hasSize(1)))
                .andExpect(jsonPath("$.messages[0].system.event").value("deal_created"))
                .andExpect(jsonPath("$.messages[0].system.params.pitch").value("I film food every week."))
                .andExpect(jsonPath("$.messages[0].system.params.amount").value(250_000));
        assertThat(one("select m.created_at = d.created_at from messages m join deals d on d.id = m.deal_id where d.id = ?::uuid",
                Boolean.class, dealId)).isTrue();
        sent(brand, dealId, "Welcome");
        messages(creator, dealId).andExpect(jsonPath("$.messages[*].kind", contains("system", "user")));
    }

    @Test
    @DisplayName("FR-23, FR-03: a party sends text, files or both; the other side reads the message and its files, nobody outside the deal does, and no admin while the deal is not disputed")
    void sendWithAndWithoutAttachments() throws Exception {
        Account brand = approved("BRAND", "Zain Cafe");
        Account creator = approved("CREATOR", "Ali Eats");
        Account otherBrand = approved("BRAND", "Dijla Books");
        Account admin = new Account("", adminAuth());
        String dealId = dealBetween(brand, creator);
        String image = uploaded(creator, "MESSAGE_ATTACHMENT");
        String pdf = JsonPath.read(upload(creator, PDF, "MESSAGE_ATTACHMENT").andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString(), "$.id");
        refused(file(brand, image), 404, "file_not_found");

        send(brand, dealId, "  Hello Ali  ").andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").isNotEmpty())
                .andExpect(jsonPath("$.dealId").value(dealId))
                .andExpect(jsonPath("$.kind").value("user"))
                .andExpect(jsonPath("$.authorUserId").value(brand.id()))
                .andExpect(jsonPath("$.authorParty").value("brand"))
                .andExpect(jsonPath("$.authorName").value("Zain Cafe"))
                .andExpect(jsonPath("$.body").value("Hello Ali"))
                .andExpect(jsonPath("$.attachments", empty()))
                .andExpect(jsonPath("$.createdAt").isNotEmpty())
                .andExpect(jsonPath("$.system").value(nullValue()));
        send(creator, dealId, "The brief and a shot", image, pdf).andExpect(status().isCreated())
                .andExpect(jsonPath("$.authorParty").value("creator"))
                .andExpect(jsonPath("$.attachments[*].id", contains(image, pdf)))
                .andExpect(jsonPath("$.attachments[0].contentType").value("image/png"))
                .andExpect(jsonPath("$.attachments[1].contentType").value("application/pdf"))
                .andExpect(jsonPath("$.attachments[0].url").value("/api/v1/files/" + image));
        String onlyFile = uploaded(creator, "MESSAGE_ATTACHMENT");
        send(creator, dealId, "", onlyFile).andExpect(status().isCreated()).andExpect(jsonPath("$.body").value(""));

        messages(brand, dealId).andExpect(status().isOk())
                .andExpect(jsonPath("$.messages[*].kind", contains("system", "user", "user", "user")))
                .andExpect(jsonPath("$.messages[1].body").value("Hello Ali"))
                .andExpect(jsonPath("$.messages[2].authorName").value("Ali Eats"))
                .andExpect(jsonPath("$.messages[2].attachments[*].id", contains(image, pdf)))
                .andExpect(jsonPath("$.messages[3].attachments[*].id", contains(onlyFile)));
        file(brand, image).andExpect(status().isOk()).andExpect(content().bytes(PNG));
        file(brand, pdf).andExpect(status().isOk()).andExpect(content().bytes(PDF));
        for (Account outsider : new Account[] {otherBrand, admin}) {
            refused(file(outsider, image), 404, "file_not_found");
        }
    }

    @Test
    @DisplayName("FR-23: an attachment is a JPG, PNG or PDF; another type is refused at upload")
    void wrongFileTypeRefused() throws Exception {
        Account creator = approved("CREATOR", "Ali Eats");

        refused(upload(creator, GIF, "MESSAGE_ATTACHMENT"), 415, "file_type_not_allowed");
        upload(creator, PDF, "MESSAGE_ATTACHMENT").andExpect(status().isCreated());
        upload(creator, PNG, "MESSAGE_ATTACHMENT").andExpect(status().isCreated());
    }

    @Test
    @DisplayName("FR-23: a file is attached only by its uploader, only as a message attachment, and only once")
    void anotherUsersFileRefused() throws Exception {
        Account brand = approved("BRAND", "Zain Cafe");
        Account creator = approved("CREATOR", "Ali Eats");
        String dealId = dealBetween(brand, creator);
        String mine = uploaded(brand, "MESSAGE_ATTACHMENT");

        refused(send(brand, dealId, "Look", uploaded(creator, "MESSAGE_ATTACHMENT")), 400, "file_not_allowed");
        refused(send(brand, dealId, "Look", uploaded(brand, "PAYMENT_RECEIPT")), 400, "file_not_allowed");
        refused(send(brand, dealId, "Look", UUID.randomUUID().toString()), 400, "file_not_allowed");
        refused(send(brand, dealId, "Look", "not-a-file"), 400, "file_not_allowed");
        refused(send(brand, dealId, "Look", mine, mine), 400, "file_not_allowed");
        sent(brand, dealId, "Look", mine);
        refused(send(brand, dealId, "Again", mine), 400, "file_not_allowed");
        messages(creator, dealId).andExpect(jsonPath("$.messages", hasSize(2)));
    }

    @Test
    @DisplayName("FR-23: a message has up to 2,000 characters and up to 5 files, and is not empty")
    void limits() throws Exception {
        Account brand = approved("BRAND", "Zain Cafe");
        Account creator = approved("CREATOR", "Ali Eats");
        String dealId = dealBetween(brand, creator);
        List<String> files = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            files.add(uploaded(brand, "MESSAGE_ATTACHMENT"));
        }

        refused(send(brand, dealId, "x".repeat(2001)), 400, "validation_failed");
        send(brand, dealId, "x".repeat(2001)).andExpect(jsonPath("$.fields.body").isNotEmpty());
        refused(send(brand, dealId, ""), 400, "validation_failed");
        refused(send(brand, dealId, "   "), 400, "validation_failed");
        refused(send(brand, dealId, null), 400, "validation_failed");
        refused(mvc.perform(post("/api/v1/deals/" + dealId + "/messages").header(HttpHeaders.AUTHORIZATION, brand.auth())), 400, "validation_failed");
        send(brand, dealId, "Six", files.toArray(String[]::new)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields.attachmentFileIds").isNotEmpty());

        send(brand, dealId, "x".repeat(2000)).andExpect(status().isCreated());
        send(brand, dealId, "Five", files.subList(0, 5).toArray(String[]::new)).andExpect(status().isCreated())
                .andExpect(jsonPath("$.attachments", hasSize(5)));
        messages(creator, dealId).andExpect(jsonPath("$.messages", hasSize(3)));
    }

    @Test
    @DisplayName("FR-23: once a deal is cancelled or completed its thread is read-only: sending answers invalid_state and both sides still read it")
    void readOnlyOnceTheDealHasEnded() throws Exception {
        Account brand = approved("BRAND", "Zain Cafe");
        Account creator = approved("CREATOR", "Ali Eats");
        String cancelled = dealBetween(brand, creator);
        sent(creator, cancelled, "Before");
        cancel(brand, cancelled).andExpect(status().isOk()).andExpect(jsonPath("$.can.sendMessage").value(false));

        refused(send(brand, cancelled, "After"), 409, "invalid_state");
        refused(send(creator, cancelled, "After"), 409, "invalid_state");
        messages(creator, cancelled).andExpect(status().isOk())
                .andExpect(jsonPath("$.messages[*].system.event", contains("deal_created", "deal_cancelled")))
                .andExpect(jsonPath("$.messages[1].body").value("Before"));

        String completed = activeDeal(brand, approved("CREATOR", "Sara Travels"));
        asSystem("update deals set state = 'COMPLETED', completed_at = now() where id = ?::uuid", completed);
        refused(send(brand, completed, "After"), 409, "invalid_state");
        deal(brand, completed).andExpect(jsonPath("$.can.sendMessage").value(false));
        messages(brand, completed).andExpect(status().isOk());
    }

    @Test
    @DisplayName("FR-23: the thread is read oldest first, in pages that go backwards from the newest: 50 by default, 100 at most")
    void orderAndPaging() throws Exception {
        Account brand = approved("BRAND", "Zain Cafe");
        Account creator = approved("CREATOR", "Ali Eats");
        String dealId = dealBetween(brand, creator);
        List<String> ids = new ArrayList<>();
        for (int i = 1; i <= 5; i++) {
            ids.add(sent(i % 2 == 0 ? brand : creator, dealId, "Message " + i));
        }

        messages(brand, dealId, "limit", "2").andExpect(status().isOk())
                .andExpect(jsonPath("$.messages[*].body", contains("Message 4", "Message 5")))
                .andExpect(jsonPath("$.hasMore").value(true));
        messages(brand, dealId, "limit", "2", "before", ids.get(3))
                .andExpect(jsonPath("$.messages[*].body", contains("Message 2", "Message 3")))
                .andExpect(jsonPath("$.hasMore").value(true));
        messages(brand, dealId, "limit", "2", "before", ids.get(1))
                .andExpect(jsonPath("$.messages[*].kind", contains("system", "user")))
                .andExpect(jsonPath("$.messages[1].body").value("Message 1"))
                .andExpect(jsonPath("$.hasMore").value(false));
        messages(brand, dealId, "limit", "6").andExpect(jsonPath("$.messages", hasSize(6))).andExpect(jsonPath("$.hasMore").value(false));
        messages(brand, dealId).andExpect(jsonPath("$.messages", hasSize(6)));

        for (String bad : new String[] {"0", "101", "-1", "many"}) {
            messages(brand, dealId, "limit", bad).andExpect(status().isBadRequest()).andExpect(jsonPath("$.fields.limit").isNotEmpty());
        }
        messages(brand, dealId, "limit", "100").andExpect(status().isOk());
        String elsewhere = sent(brand, dealBetween(brand, approved("CREATOR", "Sara Travels")), "Elsewhere");
        for (String bad : new String[] {"not-an-id", UUID.randomUUID().toString(), elsewhere}) {
            messages(brand, dealId, "before", bad).andExpect(status().isBadRequest()).andExpect(jsonPath("$.fields.before").isNotEmpty());
        }
    }

    @Test
    @DisplayName("FR-23: with more than a page of messages the default page holds the newest 50")
    void defaultPage() throws Exception {
        Account brand = approved("BRAND", "Zain Cafe");
        Account creator = approved("CREATOR", "Ali Eats");
        String dealId = dealBetween(brand, creator);
        for (int i = 1; i <= 26; i++) {
            sent(brand, dealId, "B" + i);
            sent(creator, dealId, "C" + i);
        }

        messages(brand, dealId).andExpect(jsonPath("$.messages", hasSize(50)))
                .andExpect(jsonPath("$.hasMore").value(true))
                .andExpect(jsonPath("$.messages[0].body").value("B2"))
                .andExpect(jsonPath("$.messages[49].body").value("C26"));
    }

    @Test
    @DisplayName("NFR-05: sending is limited to 30 messages a minute per user")
    void rateLimit() throws Exception {
        Account brand = approved("BRAND", "Zain Cafe");
        Account creator = approved("CREATOR", "Ali Eats");
        String dealId = dealBetween(brand, creator);
        for (int i = 0; i < 30; i++) {
            send(brand, dealId, "Message " + i).andExpect(status().isCreated());
        }

        refused(send(brand, dealId, "One more"), 429, "rate_limited");
        send(creator, dealId, "Mine still goes").andExpect(status().isCreated());
    }

    @Test
    @DisplayName("FR-03: anyone outside the deal gets deal_not_found, an admin on a deal that is not disputed included; an admin reads a disputed deal's thread and files, audited, and writes nothing, while its two sides still write (FR-24)")
    void whoReads() throws Exception {
        Account brand = approved("BRAND", "Zain Cafe");
        Account creator = approved("CREATOR", "Ali Eats");
        Account otherBrand = approved("BRAND", "Dijla Books");
        Account otherCreator = approved("CREATOR", "Sara Travels");
        Account admin = new Account("", adminAuth());
        String dealId = activeDeal(brand, creator);
        String image = uploaded(creator, "MESSAGE_ATTACHMENT");
        sent(creator, dealId, "A shot", image);

        for (Account outsider : new Account[] {otherBrand, otherCreator, admin}) {
            refused(messages(outsider, dealId), 404, "deal_not_found");
        }
        for (Account outsider : new Account[] {otherBrand, otherCreator}) {
            refused(send(outsider, dealId, "Hello"), 404, "deal_not_found");
        }
        send(admin, dealId, "Hello").andExpect(status().isForbidden());
        refused(messages(brand, UUID.randomUUID().toString()), 404, "deal_not_found");
        refused(messages(brand, "not-an-id"), 404, "deal_not_found");
        refused(send(brand, UUID.randomUUID().toString(), "Hello"), 404, "deal_not_found");
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/api/v1/deals/" + dealId + "/messages"))
                .andExpect(status().isUnauthorized());
        assertThat(audit("deal", dealId)).extracting(AuditLog::getAction).doesNotContain("thread_read_by_admin");

        asSystem("update deals set state = 'DISPUTED' where id = ?::uuid", dealId);
        messages(admin, dealId).andExpect(status().isOk())
                .andExpect(jsonPath("$.messages[?(@.kind == 'user')].body", contains("A shot")));
        file(admin, image).andExpect(status().isOk());
        send(admin, dealId, "Hello").andExpect(status().isForbidden());
        assertThat(audit("deal", dealId)).extracting(AuditLog::getAction, AuditLog::getFromState, AuditLog::getToState)
                .contains(tuple("thread_read_by_admin", "DISPUTED", "DISPUTED"));
        assertThat(audit("deal", dealId).stream().filter(row -> row.getAction().equals("thread_read_by_admin")))
                .allSatisfy(row -> assertThat(row.getActorId()).isNotNull());
        refused(messages(otherBrand, dealId), 404, "deal_not_found");
        messages(brand, dealId).andExpect(status().isOk());
        send(brand, dealId, "While disputed").andExpect(status().isCreated());

        asSystem("update deals set state = 'ACTIVE' where id = ?::uuid", dealId);
        refused(messages(admin, dealId), 404, "deal_not_found");
        refused(file(admin, image), 404, "file_not_found");
    }
}
