package iq.wasla.accounts;

import java.util.Locale;

import iq.wasla.common.mail.EmailSender;
import iq.wasla.common.mail.MailSendException;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.MessageSource;
import org.springframework.stereotype.Component;

/**
 * The one {@link AccountMailer}: renders each email in the user's language and hands it to the
 * configured {@link EmailSender}. A failure to send never fails the request that triggered it
 * (sign-up still succeeds and the user can ask for the link again); it is logged with the user
 * id only, never the link, which holds a live token.
 */
@Component
class TemplatedAccountMailer implements AccountMailer {

    private static final Logger log = LoggerFactory.getLogger(TemplatedAccountMailer.class);

    private final MessageSource messages;
    private final EmailSender sender;

    TemplatedAccountMailer(MessageSource messages, EmailSender sender) {
        this.messages = messages;
        this.sender = sender;
    }

    @Override
    public void sendEmailVerification(User user, String link) {
        try {
            Locale locale = user.getLocale().toJavaLocale();
            String subject = messages.getMessage("email.verify.subject", null, locale);
            String body = messages.getMessage("email.verify.body", new Object[] {user.getDisplayName(), link}, locale);
            sender.send(user.getEmail(), subject, body, null);
        } catch (RuntimeException e) {
            log.warn("Verification email not sent. user={} reason={}", user.getId(), reason(e));
        }
    }

    /** A {@link MailSendException} message is safe to log by contract; for anything else only the type is. */
    private static String reason(RuntimeException e) {
        return e instanceof MailSendException ? e.getMessage() : e.getClass().getSimpleName();
    }
}
