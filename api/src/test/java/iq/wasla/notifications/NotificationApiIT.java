package iq.wasla.notifications;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;

/** PRD N1, FR-30: the notification endpoints (THE-22 N-04). */
class NotificationApiIT extends NotificationsIntegrationTest {

    @Test
    @DisplayName("FR-30: the list is the caller's own, newest first, in pages, with the unread count; the count endpoint agrees")
    void listAndCount() throws Exception {
        Account brand = approved("BRAND", "Zain Cafe");
        Account creator = approved("CREATOR", "Ali Eats");
        String first = campaign(brand, new Spec());
        Spec spec = new Spec();
        spec.title = "Second campaign";
        String second = campaign(brand, spec);
        spec.title = "Third campaign";
        String third = campaign(brand, spec);
        for (String campaign : List.of(first, second, third)) {
            applied(creator, campaign);
        }

        notifications(brand).andExpect(status().isOk())
                .andExpect(jsonPath("$.items", hasSize(3))).andExpect(jsonPath("$.page").value(1))
                .andExpect(jsonPath("$.pageSize").value(20)).andExpect(jsonPath("$.total").value(3))
                .andExpect(jsonPath("$.pageCount").value(1)).andExpect(jsonPath("$.unread").value(3))
                .andExpect(jsonPath("$.items[0].campaignId").value(third))
                .andExpect(jsonPath("$.items[2].campaignId").value(first));
        notifications(brand, "page", "2", "pageSize", "2").andExpect(status().isOk())
                .andExpect(jsonPath("$.items", hasSize(1))).andExpect(jsonPath("$.page").value(2))
                .andExpect(jsonPath("$.pageSize").value(2)).andExpect(jsonPath("$.total").value(3))
                .andExpect(jsonPath("$.pageCount").value(2)).andExpect(jsonPath("$.items[0].campaignId").value(first));
        notifications(brand, "pageSize", "1000").andExpect(jsonPath("$.pageSize").value(100));
        notifications(brand, "page", "0").andExpect(jsonPath("$.page").value(1));
        assertThat(unread(brand)).isEqualTo(3);

        notifications(creator).andExpect(jsonPath("$.items", hasSize(0))).andExpect(jsonPath("$.total").value(0))
                .andExpect(jsonPath("$.unread").value(0));
        assertThat(unread(creator)).isZero();
        mvc.perform(get("/api/v1/me/notifications")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/me/notifications/unread-count")).andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("FR-30, NFR-03: marking one read is the caller's own notice only, and safe to repeat; someone else's answers 404")
    void markOne() throws Exception {
        Account brand = approved("BRAND", "Zain Cafe");
        Account creator = approved("CREATOR", "Ali Eats");
        applied(creator, campaign(brand, new Spec()));
        Spec spec = new Spec();
        spec.title = "Second campaign";
        applied(creator, campaign(brand, spec));
        Object id = notices(brand).getFirst().get("id");

        refused(markRead(creator, id), 404, "not_found");
        refused(markRead(brand, UUID.randomUUID()), 404, "not_found");
        refused(markRead(brand, "not-an-id"), 404, "not_found");
        mvc.perform(post("/api/v1/me/notifications/" + id + "/read")).andExpect(status().isUnauthorized());
        assertThat(unread(brand)).isEqualTo(2);

        markRead(brand, id).andExpect(status().isNoContent());
        Map<String, Object> read = notices(brand).getFirst();
        assertThat(read).containsEntry("id", id);
        assertThat(read.get("readAt")).isNotNull();
        markRead(brand, id).andExpect(status().isNoContent());
        assertThat(notices(brand).getFirst()).containsEntry("readAt", read.get("readAt"));
        assertThat(unread(brand)).isEqualTo(1);
        notifications(brand).andExpect(jsonPath("$.unread").value(1)).andExpect(jsonPath("$.total").value(2));
    }

    @Test
    @DisplayName("FR-30, NFR-03: marking all read clears the caller's count and nobody else's")
    void markAll() throws Exception {
        Account brand = approved("BRAND", "Zain Cafe");
        Account creator = approved("CREATOR", "Ali Eats");
        String application = applied(creator, campaign(brand, new Spec()));
        decide(brand, application, "shortlist").andExpect(status().isOk());
        assertThat(unread(brand)).isEqualTo(1);
        assertThat(unread(creator)).isEqualTo(1);

        mvc.perform(post("/api/v1/me/notifications/read-all")).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/v1/me/notifications/read-all").header(HttpHeaders.AUTHORIZATION, brand.auth()))
                .andExpect(status().isNoContent());

        assertThat(unread(brand)).isZero();
        assertThat(notices(brand)).allSatisfy(notice -> assertThat(notice.get("readAt")).isNotNull());
        assertThat(unread(creator)).isEqualTo(1);
        mvc.perform(post("/api/v1/me/notifications/read-all").header(HttpHeaders.AUTHORIZATION, brand.auth()))
                .andExpect(status().isNoContent());
    }

    @Test
    @DisplayName("FR-30: every email switch is on until the user turns it off; a change is the caller's own and a topic left out keeps its setting")
    void prefs() throws Exception {
        Account brand = approved("BRAND", "Zain Cafe");
        Account creator = approved("CREATOR", "Ali Eats");

        prefsOf(brand).andExpect(status().isOk());
        for (String topic : List.of("applications", "terms", "deliverables", "payments", "messages")) {
            prefsOf(brand).andExpect(jsonPath("$." + topic).value(true));
        }
        prefs(brand, "{\"applications\":false,\"terms\":true,\"deliverables\":true,\"payments\":false,\"messages\":true}")
                .andExpect(status().isOk()).andExpect(jsonPath("$.applications").value(false))
                .andExpect(jsonPath("$.payments").value(false)).andExpect(jsonPath("$.messages").value(true));
        prefs(brand, "{\"payments\":true,\"messages\":false}").andExpect(status().isOk())
                .andExpect(jsonPath("$.applications").value(false)).andExpect(jsonPath("$.payments").value(true))
                .andExpect(jsonPath("$.messages").value(false));
        prefsOf(brand).andExpect(jsonPath("$.applications").value(false)).andExpect(jsonPath("$.terms").value(true))
                .andExpect(jsonPath("$.deliverables").value(true)).andExpect(jsonPath("$.payments").value(true))
                .andExpect(jsonPath("$.messages").value(false));

        prefsOf(creator).andExpect(jsonPath("$.applications").value(true)).andExpect(jsonPath("$.messages").value(true));
        mvc.perform(get("/api/v1/me/notification-prefs")).andExpect(status().isUnauthorized());
        assertThat(one("select count(*) from notification_prefs where user_id = ?::uuid", Integer.class, brand.id())).isEqualTo(5);
    }

    private org.springframework.test.web.servlet.ResultActions prefsOf(Account account) throws Exception {
        return mvc.perform(get("/api/v1/me/notification-prefs").header(HttpHeaders.AUTHORIZATION, account.auth()));
    }
}
