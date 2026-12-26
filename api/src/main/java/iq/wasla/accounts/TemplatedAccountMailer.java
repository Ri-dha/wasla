package iq.wasla.accounts;

import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import iq.wasla.common.mail.EmailSender;
import iq.wasla.common.mail.EmailTemplates;
import iq.wasla.common.mail.MailConfig;
import iq.wasla.common.mail.MailSendException;
import iq.wasla.common.mail.RenderedEmail;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.core.task.TaskExecutor;
import org.springframework.core.task.TaskRejectedException;
import org.springframework.stereotype.Component;

/**
 * The one {@link AccountMailer}: renders each email in the user's language with
 * {@link EmailTemplates} and hands it to the configured {@link EmailSender}. Another account
 * email is one more method that calls {@link #send} with its template key and variables.
 *
 * <p>Rendering and sending run on the mail executor, not the request thread: a slow or failing
 * provider never holds a request, and forgot-password takes the same time whether or not the
 * address has an account. Nothing here throws to the caller. A full queue, a rendering error or
 * a sending failure is logged with the template key and the user id only, never the link, which
 * holds a live token; the user can ask for the email again.
 */
@Component
class TemplatedAccountMailer implements AccountMailer {

    private static final Logger log = LoggerFactory.getLogger(TemplatedAccountMailer.class);

    private final EmailTemplates templates;
    private final EmailSender sender;
    private final TaskExecutor executor;

    TemplatedAccountMailer(EmailTemplates templates, EmailSender sender,
            @Qualifier(MailConfig.MAIL_TASK_EXECUTOR) TaskExecutor executor) {
        this.templates = templates;
        this.sender = sender;
        this.executor = executor;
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

    @Override
    public void sendDocumentApproved(User user, String link) {
        send("review.approved", user, Map.of("name", user.getDisplayName(), EmailTemplates.LINK, link));
    }

    @Override
    public void sendDocumentRejected(User user, String note, String link) {
        send("review.rejected", user, Map.of(
                "name", user.getDisplayName(),
                EmailTemplates.LINK, link,
                EmailTemplates.NOTE, note == null ? "" : note));
    }

    @Override
    public void sendPasswordChanged(User user, String link) {
        send("password-changed", user, Map.of("name", user.getDisplayName(), EmailTemplates.LINK, link));
    }

    @Override
    public void sendEmailChangeConfirmation(User user, String newEmail, String link) {
        send("email-change.confirm", user.getId(), newEmail, user.getLocale(), Map.of(
                "name", user.getDisplayName(),
                EmailTemplates.LINK, link,
                "hours", String.valueOf(AuthService.VERIFICATION_TTL.toHours())));
    }

    @Override
    public void sendEmailChangeRequested(User user, String newEmail, String link) {
        send("email-change.requested", user, Map.of(
                "name", user.getDisplayName(), "email", newEmail, EmailTemplates.LINK, link));
    }

    @Override
    public void sendAccountDeleted(String email, String name, UiLocale locale, String link) {
        send("account-deleted", null, email, locale, Map.of("name", name, EmailTemplates.LINK, link));
    }

    /** Queues the template {@code email.<templateKey>.*} for the user; never blocks and never throws. */
    private void send(String templateKey, User user, Map<String, String> vars) {
        // Read the entity here: the worker thread must not touch it.
        send(templateKey, user.getId(), user.getEmail(), user.getLocale(), vars);
    }

    private void send(String templateKey, UUID userId, String to, UiLocale language, Map<String, String> vars) {
        Locale locale = language.toJavaLocale();
        try {
            executor.execute(() -> renderAndSend(templateKey, userId, to, locale, vars));
        } catch (TaskRejectedException e) {
            log.warn("Email '{}' dropped: the mail queue is full. user={}", templateKey, userId);
        } catch (RuntimeException e) {
            log.warn("Email '{}' not sent. user={} reason={}", templateKey, userId, reason(e));
        }
    }

    private void renderAndSend(String templateKey, UUID userId, String to, Locale locale, Map<String, String> vars) {
        try {
            RenderedEmail email = templates.render(templateKey, locale, vars);
            sender.send(to, email.subject(), email.textBody(), email.htmlBody());
        } catch (RuntimeException e) {
            log.warn("Email '{}' not sent. user={} reason={}", templateKey, userId, reason(e));
        }
    }

    /** A {@link MailSendException} message is safe to log by contract; for anything else only the type is. */
    private static String reason(RuntimeException e) {
        return e instanceof MailSendException ? e.getMessage() : e.getClass().getSimpleName();
    }
}
