package iq.wasla.accounts;

import java.time.Clock;
import java.util.regex.Pattern;

import iq.wasla.common.audit.AuditLogService;
import iq.wasla.common.rls.RlsContext;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/** Creates the first admin from {@code wasla.admin.email} when no admin exists (FR-04). */
@Component
class AdminBootstrap implements ApplicationRunner {

    static final String DISPLAY_NAME = "Wasla Admin";

    enum Outcome {
        NOT_CONFIGURED, INVALID_EMAIL, ADMIN_EXISTS, EMAIL_TAKEN, CREATED
    }

    private static final Logger log = LoggerFactory.getLogger(AdminBootstrap.class);
    private static final Pattern EMAIL = Pattern.compile("[^@\\s]+@[^@\\s]+");

    private final UserRepository users;
    private final AuditLogService audit;
    private final TransactionTemplate tx;
    private final Clock clock;
    private final String configuredEmail;

    AdminBootstrap(UserRepository users, AuditLogService audit, TransactionTemplate tx, Clock clock,
            @Value("${wasla.admin.email:}") String configuredEmail) {
        this.users = users;
        this.audit = audit;
        this.tx = tx;
        this.clock = clock;
        this.configuredEmail = configuredEmail;
    }

    @Override
    public void run(ApplicationArguments args) {
        ensureAdmin();
    }

    Outcome ensureAdmin() {
        if (configuredEmail == null || configuredEmail.isBlank()) {
            return Outcome.NOT_CONFIGURED;
        }
        String email = AuthService.normalise(configuredEmail);
        if (!EMAIL.matcher(email).matches()) {
            log.warn("WASLA_ADMIN_EMAIL is not an email address: no admin created.");
            return Outcome.INVALID_EMAIL;
        }
        try {
            return RlsContext.asSystem(tx, () -> create(email));
        } catch (DataIntegrityViolationException e) {
            // Another instance starting at the same moment inserted the same email first.
            log.info("First admin already created by another instance.");
            return Outcome.ADMIN_EXISTS;
        }
    }

    private Outcome create(String email) {
        if (users.existsByRole(UserRole.ADMIN)) {
            return Outcome.ADMIN_EXISTS;
        }
        User taken = users.findByEmailIgnoreCase(email).orElse(null);
        // An admin here was committed by another instance between the two reads.
        if (taken != null && taken.getRole() == UserRole.ADMIN) {
            return Outcome.ADMIN_EXISTS;
        }
        if (taken != null) {
            log.warn("WASLA_ADMIN_EMAIL belongs to a {} account (user={}): it was not changed and no admin was created.",
                    taken.getRole(), taken.getId());
            return Outcome.EMAIL_TAKEN;
        }
        User admin = new User(email, null, UserRole.ADMIN, DISPLAY_NAME, UiLocale.en);
        admin.markEmailVerified(clock.instant());
        admin = users.saveAndFlush(admin);
        audit.record("user", admin.getId(), "admin_bootstrapped", null, admin.getStatus().name());
        log.info("First admin created from WASLA_ADMIN_EMAIL (user={}). It has no password yet: "
                + "set one through \"Forgot password\" on the login page.", admin.getId());
        return Outcome.CREATED;
    }
}
