package iq.wasla.accounts;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/**
 * Production stand-in until a real mail sender exists (rest of THE-10): sends nothing and logs
 * only that an email was skipped. A link carries a live verification or reset token, so it is never
 * written to the log.
 */
@Component
@Profile("prod")
class UnsentAccountMailer implements AccountMailer {

    private static final Logger log = LoggerFactory.getLogger(UnsentAccountMailer.class);

    @Override
    public void sendEmailVerification(User user, String link) {
        log.warn("Verification email not sent: no mail sender is configured. user={}", user.getId());
    }

    @Override
    public void sendPasswordReset(User user, String link) {
        log.warn("Password reset email not sent: no mail sender is configured. user={}", user.getId());
    }
}
