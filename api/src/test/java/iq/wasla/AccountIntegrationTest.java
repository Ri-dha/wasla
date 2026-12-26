package iq.wasla;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.concurrent.atomic.AtomicInteger;

import jakarta.servlet.http.Cookie;

import com.jayway.jsonpath.JsonPath;

import iq.wasla.deals.DealsIntegrationTest;

import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** Real accounts with their sessions, for Settings, the dashboards, the export and account deletion (THE-38). */
public abstract class AccountIntegrationTest extends DealsIntegrationTest {

    protected static final String PASSWORD = "correct horse battery";
    protected static final String REFRESH_COOKIE = "wasla_refresh";
    private static final AtomicInteger IP = new AtomicInteger(1);

    protected String emailOf(Account account) {
        return one("select email from users where id = ?::uuid", String.class, account.id());
    }

    protected ResultActions me(Account account) throws Exception {
        return mvc.perform(get("/api/v1/me").header(HttpHeaders.AUTHORIZATION, account.auth()));
    }

    protected ResultActions login(String email, String password) throws Exception {
        return mvc.perform(fromNewAddress(post("/api/v1/auth/login")).contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"%s\",\"password\":\"%s\"}".formatted(email, password)));
    }

    /** A second signed-in session of the account: its refresh cookie. */
    protected Cookie session(Account account) throws Exception {
        MvcResult result = login(emailOf(account), PASSWORD).andExpect(status().isOk()).andReturn();
        return result.getResponse().getCookie(REFRESH_COOKIE);
    }

    protected ResultActions refresh(Cookie cookie) throws Exception {
        return mvc.perform(post("/api/v1/auth/refresh").cookie(cookie));
    }

    protected ResultActions postJson(Account account, String path, String body) throws Exception {
        return mvc.perform(post(path).header(HttpHeaders.AUTHORIZATION, account.auth())
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    protected ResultActions setLocale(Account account, String locale) throws Exception {
        return mvc.perform(put("/api/v1/me/locale").header(HttpHeaders.AUTHORIZATION, account.auth())
                .contentType(MediaType.APPLICATION_JSON).content("{\"locale\":\"" + locale + "\"}"));
    }

    protected ResultActions changePassword(Account account, String current, String next) throws Exception {
        return postJson(account, "/api/v1/me/password",
                "{\"currentPassword\":\"%s\",\"newPassword\":\"%s\"}".formatted(current, next));
    }

    protected ResultActions changeEmail(Account account, String email, String password) throws Exception {
        return postJson(account, "/api/v1/me/email", "{\"email\":\"%s\",\"password\":\"%s\"}".formatted(email, password));
    }

    protected ResultActions confirmEmail(String token) throws Exception {
        return mvc.perform(post("/api/v1/auth/confirm-email-change").contentType(MediaType.APPLICATION_JSON)
                .content("{\"token\":\"" + token + "\"}"));
    }

    protected ResultActions deletePreview(Account account) throws Exception {
        return mvc.perform(get("/api/v1/me/delete-preview").header(HttpHeaders.AUTHORIZATION, account.auth()));
    }

    protected ResultActions deleteAccount(Account account, String password) throws Exception {
        return postJson(account, "/api/v1/me/delete", "{\"password\":\"" + password + "\"}");
    }

    protected ResultActions dashboard(Account account, String role) throws Exception {
        return mvc.perform(get("/api/v1/me/dashboard/" + role).header(HttpHeaders.AUTHORIZATION, account.auth()));
    }

    protected ResultActions export(Account account) throws Exception {
        return mvc.perform(get("/api/v1/me/export").header(HttpHeaders.AUTHORIZATION, account.auth()));
    }

    protected String invited(Account brand, String campaignId, Account creator) throws Exception {
        return JsonPath.read(postJson(brand, "/api/v1/me/campaigns/" + campaignId + "/invitations",
                "{\"creatorId\":\"" + creatorProfileId(creator) + "\"}")
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.id");
    }

    protected void niches(Account creator, String... nicheIds) {
        for (int i = 0; i < nicheIds.length; i++) {
            asSystem("insert into creator_profile_niches (creator_profile_id, position, niche_id) values (?::uuid, ?, ?)",
                    creatorProfileId(creator), i, nicheIds[i]);
        }
    }

    /** Signs up with a chosen address, from an address of its own so sign-up limits do not meet. */
    protected ResultActions signUpWith(String email, String role, String name) throws Exception {
        int n = IP.getAndIncrement();
        return mvc.perform(Signups.signup("""
                {"email":"%s","password":"correct horse battery","role":"%s","displayName":"%s","locale":"en"}
                """.formatted(email, role, name)).with(r -> {
                    r.setRemoteAddr("10.89.%d.%d".formatted((n >> 8) & 255, n & 255));
                    return r;
                }));
    }

    protected static String tokenIn(String link) {
        return link.substring(link.indexOf("token=") + "token=".length());
    }

    private static MockHttpServletRequestBuilder fromNewAddress(MockHttpServletRequestBuilder request) {
        int n = IP.getAndIncrement();
        return request.with(r -> {
            r.setRemoteAddr("10.88.%d.%d".formatted((n >> 8) & 255, n & 255));
            return r;
        });
    }
}
