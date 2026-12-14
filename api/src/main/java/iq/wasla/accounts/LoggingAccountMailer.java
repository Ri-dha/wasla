package iq.wasla.accounts;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.MessageSource;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/**
 * Development mailer: renders the localised email and writes it to the log instead of
 * sending it, so the verification or reset link can be copied from the API's console. Never active in
 * the prod profile: the link holds a live token and must not reach the logs there.
 */
@Component
@Profile("!prod")
class LoggingAccountMailer implements AccountMailer {

    private static final Logger log = LoggerFactory.getLogger(LoggingAccountMailer.class);

    private final MessageSource messages;

    LoggingAccountMailer(MessageSource messages) {
        this.messages = messages;
    }

    @Override
    public void sendEmailVerification(User user, String link) {
        java.util.Locale locale = user.getLocale().toJavaLocale();
        String subject = messages.getMessage("email.verify.subject", null, locale);
        String body = messages.getMessage("email.verify.body", new Object[] {user.getDisplayName(), link}, locale);
        log.info("Email (not sent, dev mailer) to={} subject=\"{}\" body=\"{}\"", user.getEmail(), subject, body);
    }

    @Override
    public void sendPasswordReset(User user, String link) {
        java.util.Locale locale = user.getLocale().toJavaLocale();
        String subject = messages.getMessage("email.reset.subject", null, locale);
        String body = messages.getMessage("email.reset.body", new Object[] {user.getDisplayName(), link}, locale);
        log.info("Email (not sent, dev mailer) to={} subject=\"{}\" body=\"{}\"", user.getEmail(), subject, body);
    }
}
