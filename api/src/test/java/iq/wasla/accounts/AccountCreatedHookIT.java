package iq.wasla.accounts;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

import iq.wasla.IntegrationTest;
import iq.wasla.Signups;
import iq.wasla.common.rls.RlsContext;
import iq.wasla.common.web.ApiException;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

/** THE-13 (FR-01, FR-05): sign-up runs every AccountCreatedHook inside its own transaction. */
@AutoConfigureMockMvc
class AccountCreatedHookIT extends IntegrationTest {

    private static final String FAILING_NAME = "Hook Fails";

    record Call(UUID userId, UserRole role, boolean inTransaction, boolean system, int userRowsSeen) {
    }

    static class RecordingHook implements AccountCreatedHook {

        final List<Call> calls = new CopyOnWriteArrayList<>();
        private final JdbcTemplate jdbc;

        RecordingHook(JdbcTemplate jdbc) {
            this.jdbc = jdbc;
        }

        @Override
        public void onAccountCreated(User user) {
            calls.add(new Call(user.getId(), user.getRole(),
                    TransactionSynchronizationManager.isActualTransactionActive(),
                    Boolean.TRUE.equals(jdbc.queryForObject("select app.is_system()", Boolean.class)),
                    jdbc.queryForObject("select count(*) from users where id = ?", Integer.class, user.getId())));
            if (FAILING_NAME.equals(user.getDisplayName())) {
                throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "hook_failed", "The hook refused");
            }
        }
    }

    @TestConfiguration
    static class Hooks {

        @Bean
        RecordingHook recordingHook(JdbcTemplate jdbc) {
            return new RecordingHook(jdbc);
        }
    }

    @Autowired
    MockMvc mvc;

    @MockitoBean
    AccountMailer mailer;

    @Autowired
    RecordingHook hook;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    TransactionTemplate tx;

    @BeforeEach
    void forgetCalls() {
        hook.calls.clear();
    }

    @Test
    @DisplayName("FR-01: the hook is called once per sign-up, in the sign-up transaction, as system")
    void hookRunsOnceInsideTheSignUpTransaction() throws Exception {
        String email = uniqueEmail();

        mvc.perform(Signups.signup(body(email, "CREATOR", "Sara"))).andExpect(status().isCreated());

        assertThat(hook.calls).hasSize(1);
        Call call = hook.calls.getFirst();
        assertThat(call.userId()).isEqualTo(userId(email));
        assertThat(call.role()).isEqualTo(UserRole.CREATOR);
        assertThat(call.inTransaction()).isTrue();
        assertThat(call.system()).isTrue();
        assertThat(call.userRowsSeen()).isOne();
    }

    @Test
    @DisplayName("FR-01: a hook that throws rolls the sign-up back: no user, no document, no file")
    void failingHookLeavesNoUser() throws Exception {
        String email = uniqueEmail();

        mvc.perform(Signups.signup(body(email, "BRAND", FAILING_NAME)))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("hook_failed"));

        assertThat(hook.calls).hasSize(1);
        UUID rolledBack = hook.calls.getFirst().userId();
        assertThat(count("select count(*) from users where lower(email) = ?", email)).isZero();
        assertThat(count("select count(*) from account_documents where user_id = ?", rolledBack)).isZero();
        assertThat(count("select count(*) from files where owner_id = ?", rolledBack)).isZero();

        mvc.perform(Signups.signup(body(email, "BRAND", "Second try"))).andExpect(status().isCreated());
    }

    private int count(String sql, Object arg) {
        return RlsContext.asSystem(tx, () -> jdbc.queryForObject(sql, Integer.class, arg));
    }

    private UUID userId(String email) {
        return RlsContext.asSystem(tx,
                () -> jdbc.queryForObject("select id from users where lower(email) = ?", UUID.class, email));
    }

    private static String uniqueEmail() {
        return "hook-" + UUID.randomUUID() + "@example.com";
    }

    private static String body(String email, String role, String name) {
        return """
                {"email":"%s","password":"correct horse battery","role":"%s","displayName":"%s"}
                """.formatted(email, role, name);
    }
}
