package iq.wasla.accounts;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.UUID;

import jakarta.servlet.http.Cookie;

import com.jayway.jsonpath.JsonPath;

import iq.wasla.AccountIntegrationTest;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.MediaType;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

/** THE-38 N-08: the language, the password and the email address in Settings. */
class SettingsIT extends AccountIntegrationTest {

    @Test
    @DisplayName("FR-30: the language is saved and the next account email is written in it")
    void languageIsSavedAndUsedForEmail() throws Exception {
        Account creator = signUp("CREATOR", "Ali Eats");
        me(creator).andExpect(jsonPath("$.locale").value("en"));

        setLocale(creator, "ckb").andExpect(status().isOk()).andExpect(jsonPath("$.locale").value("ckb"));
        me(creator).andExpect(jsonPath("$.locale").value("ckb"));
        setLocale(creator, "fr").andExpect(status().isBadRequest());
        mvc.perform(put("/api/v1/me/locale").contentType(MediaType.APPLICATION_JSON).content("{\"locale\":\"ar\"}"))
                .andExpect(status().isUnauthorized());

        changePassword(creator, PASSWORD, "a brand new password").andExpect(status().isOk());
        ArgumentCaptor<User> reader = ArgumentCaptor.forClass(User.class);
        ArgumentCaptor<String> link = ArgumentCaptor.forClass(String.class);
        verify(mailer).sendPasswordChanged(reader.capture(), link.capture());
        assertThat(reader.getValue().getLocale()).isEqualTo(UiLocale.ckb);
        assertThat(link.getValue()).isEqualTo("http://localhost:3000/ckb/forgot-password");
    }

    @Test
    @DisplayName("NFR-05: a wrong current password or a new one under 8 characters changes nothing")
    void wrongCurrentPasswordIsRefused() throws Exception {
        Account brand = signUp("BRAND", "Zain Cafe");
        String before = JsonPath.read(me(brand).andReturn().getResponse().getContentAsString(), "$.passwordChangedAt");

        refused(changePassword(brand, "not my password", "a brand new password"), 403, "invalid_credentials");
        refused(changePassword(brand, PASSWORD, "short"), 400, "validation_failed");
        refused(changePassword(brand, "", "a brand new password"), 400, "validation_failed");

        me(brand).andExpect(jsonPath("$.passwordChangedAt").value(before));
        login(emailOf(brand), PASSWORD).andExpect(status().isOk());
        refused(login(emailOf(brand), "a brand new password"), 401, "invalid_credentials");
        verify(mailer, never()).sendPasswordChanged(any(), any());
    }

    @Test
    @DisplayName("NFR-05: changing the password signs out every other session, keeps this one and mails the user")
    void passwordChangeSignsOutOtherSessions() throws Exception {
        Account brand = signUp("BRAND", "Zain Cafe");
        Cookie other = session(brand);
        Cookie another = session(brand);
        Instant before = Instant.parse(JsonPath.read(me(brand).andReturn().getResponse().getContentAsString(),
                "$.passwordChangedAt"));

        Cookie kept = changePassword(brand, PASSWORD, "a brand new password").andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(brand.id()))
                .andReturn().getResponse().getCookie(REFRESH_COOKIE);

        assertThat(kept).isNotNull();
        assertThat(kept.isHttpOnly()).isTrue();
        assertThat(kept.getPath()).isEqualTo("/api/v1/auth");
        refresh(other).andExpect(status().isUnauthorized());
        refresh(another).andExpect(status().isUnauthorized());
        refresh(kept).andExpect(status().isOk()).andExpect(jsonPath("$.user.id").value(brand.id()));
        Instant after = Instant.parse(JsonPath.read(me(brand).andReturn().getResponse().getContentAsString(),
                "$.passwordChangedAt"));
        assertThat(after).isAfter(before);
        refused(login(emailOf(brand), PASSWORD), 401, "invalid_credentials");
        login(emailOf(brand), "a brand new password").andExpect(status().isOk());
        verify(mailer).sendPasswordChanged(any(User.class), anyString());
        assertThat(audit("user", brand.id())).extracting("action").contains("password_changed");
    }

    @Test
    @DisplayName("THE-38: a new email takes effect only when its link is used; until then the old one signs in and is told")
    void emailChangesWhenTheLinkIsUsed() throws Exception {
        Account creator = signUp("CREATOR", "Ali Eats");
        String oldEmail = emailOf(creator);
        String newEmail = "new-" + UUID.randomUUID() + "@example.com";

        refused(changeEmail(creator, newEmail, "not my password"), 403, "invalid_credentials");
        refused(changeEmail(creator, "not-an-email", PASSWORD), 400, "validation_failed");
        refused(changeEmail(creator, oldEmail.toUpperCase(), PASSWORD), 400, "validation_failed");
        me(creator).andExpect(jsonPath("$.pendingEmail").doesNotExist());

        changeEmail(creator, newEmail.toUpperCase(), PASSWORD).andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value(oldEmail))
                .andExpect(jsonPath("$.pendingEmail").value(newEmail));
        ArgumentCaptor<String> link = ArgumentCaptor.forClass(String.class);
        verify(mailer).sendEmailChangeConfirmation(any(User.class), eq(newEmail), link.capture());
        verify(mailer).sendEmailChangeRequested(any(User.class), eq(newEmail), eq("http://localhost:3000/en/settings"));
        assertThat(link.getValue()).startsWith("http://localhost:3000/en/confirm-email?token=");

        me(creator).andExpect(jsonPath("$.email").value(oldEmail)).andExpect(jsonPath("$.pendingEmail").value(newEmail));
        login(oldEmail, PASSWORD).andExpect(status().isOk());
        refused(login(newEmail, PASSWORD), 401, "invalid_credentials");

        confirmEmail(tokenIn(link.getValue())).andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value(newEmail))
                .andExpect(jsonPath("$.emailVerified").value(true))
                .andExpect(jsonPath("$.pendingEmail").doesNotExist());
        me(creator).andExpect(jsonPath("$.email").value(newEmail)).andExpect(jsonPath("$.emailVerified").value(true));
        login(newEmail, PASSWORD).andExpect(status().isOk());
        refused(login(oldEmail, PASSWORD), 401, "invalid_credentials");
        refused(confirmEmail(tokenIn(link.getValue())), 400, "invalid_token");
        refused(confirmEmail("no-such-token"), 400, "invalid_token");
        assertThat(audit("user", creator.id())).extracting("action").contains("email_change_requested", "email_changed");
        // The token is stored hashed only.
        assertThat(one("select count(*) from users where pending_email_token_hash = ?", Integer.class,
                tokenIn(link.getValue()))).isZero();
    }

    @Test
    @DisplayName("THE-38: asking again replaces the pending address and its link; a link past 48 hours no longer works")
    void askingAgainReplacesThePendingAddress() throws Exception {
        Account brand = signUp("BRAND", "Zain Cafe");
        String first = "first-" + UUID.randomUUID() + "@example.com";
        String second = "second-" + UUID.randomUUID() + "@example.com";

        changeEmail(brand, first, PASSWORD).andExpect(status().isOk());
        changeEmail(brand, second, PASSWORD).andExpect(status().isOk()).andExpect(jsonPath("$.pendingEmail").value(second));
        ArgumentCaptor<String> link = ArgumentCaptor.forClass(String.class);
        verify(mailer, times(2)).sendEmailChangeConfirmation(any(User.class), anyString(), link.capture());

        refused(confirmEmail(tokenIn(link.getAllValues().get(0))), 400, "invalid_token");
        asSystem("update users set pending_email_expires_at = now() - interval '1 minute' where id = ?::uuid", brand.id());
        refused(confirmEmail(tokenIn(link.getAllValues().get(1))), 400, "invalid_token");
        asSystem("update users set pending_email_expires_at = now() + interval '1 hour' where id = ?::uuid", brand.id());
        confirmEmail(tokenIn(link.getAllValues().get(1))).andExpect(status().isOk()).andExpect(jsonPath("$.email").value(second));
    }

    @Test
    @DisplayName("THE-38: an address another account has is refused with email_taken, when asked and again when confirmed")
    void emailTaken() throws Exception {
        Account brand = signUp("BRAND", "Zain Cafe");
        Account other = signUp("CREATOR", "Ali Eats");

        refused(changeEmail(brand, emailOf(other).toUpperCase(), PASSWORD), 409, "email_taken");
        me(brand).andExpect(jsonPath("$.pendingEmail").doesNotExist());

        String wanted = "wanted-" + UUID.randomUUID() + "@example.com";
        changeEmail(brand, wanted, PASSWORD).andExpect(status().isOk());
        ArgumentCaptor<String> link = ArgumentCaptor.forClass(String.class);
        verify(mailer).sendEmailChangeConfirmation(any(User.class), eq(wanted), link.capture());
        signUpWith(wanted, "CREATOR", "Quicker").andExpect(status().isCreated());

        refused(confirmEmail(tokenIn(link.getValue())), 409, "email_taken");
        assertThat(emailOf(brand)).isNotEqualTo(wanted);
    }

    @Test
    @DisplayName("NFR-03: a user's own session cannot write the address, the password or the deletion columns of their row")
    void theRowGuardsItsAddressAndPassword() throws Exception {
        Account creator = signUp("CREATOR", "Ali Eats");
        Jwt jwt = Jwt.withTokenValue("test").header("alg", "none").subject(creator.id()).claim("role", "CREATOR")
                .issuedAt(Instant.now()).expiresAt(Instant.now().plusSeconds(60)).build();
        SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(jwt));
        try {
            for (String change : new String[] {"email = 'mine@example.com'", "password_hash = '{noop}x'",
                    "pending_email = 'mine@example.com', pending_email_token_hash = 'x', pending_email_expires_at = now()",
                    "status = 'DELETED', deleted_at = now()", "password_changed_at = now()"}) {
                assertThatThrownBy(() -> tx.execute(s -> jdbc.update("update users set " + change + " where id = ?::uuid", creator.id())))
                        .as(change).rootCause().hasMessageContaining("only an admin or the system");
            }
            Integer changed = tx.execute(s -> jdbc.update("update users set locale = 'ar' where id = ?::uuid", creator.id()));
            assertThat(changed).isOne();
            assertThatThrownBy(() -> tx.execute(s -> jdbc.queryForList("select app.empty_account(?::uuid)", creator.id())))
                    .rootCause().hasMessageContaining("only system code");
        } finally {
            SecurityContextHolder.clearContext();
        }
    }
}
