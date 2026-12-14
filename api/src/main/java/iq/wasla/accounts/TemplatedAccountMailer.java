package iq.wasla.accounts;

import java.util.Map;

import iq.wasla.common.mail.EmailSender;
import iq.wasla.common.mail.EmailTemplates;
import iq.wasla.common.mail.MailSendException;
import iq.wasla.common.mail.RenderedEmail;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * The one {@link AccountMailer}: renders each email in the user's language with
 * {@link EmailTemplates} and hands it to the configured {@link EmailSender}. Another account
 * email is one more method that calls {@link #send} with its template key and variables. A failure to send never fails the request that triggered it
 * (sign-up still succeeds and the user can ask for the link again); it is logged with the user
 * id only, never the link, which holds a live token.
 */
@Component
class TemplatedAccountMailer implements AccountMailer {

    private static final Logger log = LoggerFactory.getLogger(TemplatedAccountMailer.class);

    private final EmailTemplates templates;
    private final EmailSender sender;

    TemplatedAccountMailer(EmailTemplates templates, EmailSender sender) {
        this.templates = templates;
        this.sender = sender;
    }

    @Override
    public void sendEmailVerification(User user, String link) {
        send("verify", user, Map.of(
                "name", user.getDisplayName(),
                EmailTemplates.LINK, link,
                "hours", String.valueOf(AuthService.VERIFICATION_TTL.toHours())));
    }

    @Override
    public void sendPasswordReset(User user, String link) {
        send("reset", user, Map.of("name", user.getDisplayName(), EmailTemplates.LINK, link));
    }

    /** Renders the template {@code email.<templateKey>.*} for the user and sends it; never throws. */
    private void send(String templateKey, User user, Map<String, String> vars) {
        try {
            RenderedEmail email = templates.render(templateKey, user.getLocale().toJavaLocale(), vars);
            sender.send(user.getEmail(), email.subject(), email.textBody(), email.htmlBody());
        } catch (RuntimeException e) {
            log.warn("Email '{}' not sent. user={} reason={}", templateKey, user.getId(), reason(e));
        }
    }

    /** A {@link MailSendException} message is safe to log by contract; for anything else only the type is. */
    private static String reason(RuntimeException e) {
        return e instanceof MailSendException ? e.getMessage() : e.getClass().getSimpleName();
    }
}
