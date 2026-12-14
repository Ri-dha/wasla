package iq.wasla.accounts;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import iq.wasla.common.mail.EmailSender;
import iq.wasla.common.mail.EmailTemplates;
import iq.wasla.common.mail.MailSendException;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.support.ResourceBundleMessageSource;
import org.springframework.context.support.StaticMessageSource;
import org.springframework.core.task.SyncTaskExecutor;
import org.springframework.core.task.TaskExecutor;
import org.springframework.core.task.TaskRejectedException;

/**
 * FR-02: account emails are written in the user's language and handed to the mail sender, off
 * the request thread. The executor is synchronous here so the tests are deterministic.
 */
@ExtendWith(OutputCaptureExtension.class)
class TemplatedAccountMailerTest {

    private static final String LINK = "http://localhost:3000/ar/verify-email?token=live-token-abc";
    private static final String RESET_LINK = "http://localhost:3000/ar/reset-password?token=live-token-xyz";

    record Sent(String to, String subject, String text, String html) {
    }

    private final List<Sent> sent = new ArrayList<>();
    private final EmailSender recording = (to, subject, text, html) -> sent.add(new Sent(to, subject, text, html));

    private static EmailTemplates templates() {
        ResourceBundleMessageSource source = new ResourceBundleMessageSource();
        source.setBasename("messages");
        source.setDefaultEncoding(StandardCharsets.UTF_8.name());
        source.setFallbackToSystemLocale(false);
        return new EmailTemplates(source);
    }

    private static User user(UiLocale locale) {
        return new User("sara@example.com", "hash", UserRole.CREATOR, "Sara", locale);
    }

    private TemplatedAccountMailer mailer(EmailSender sender) {
        return new TemplatedAccountMailer(templates(), sender, new SyncTaskExecutor());
    }

    @Test
    void sendsTheVerificationEmailInTheUsersLanguage() {
        TemplatedAccountMailer mailer = mailer(recording);

        mailer.sendEmailVerification(user(UiLocale.ar), LINK);
        mailer.sendEmailVerification(user(UiLocale.en), LINK);

        assertThat(sent).hasSize(2);
        assertThat(sent.get(0).to()).isEqualTo("sara@example.com");
        assertThat(sent.get(0).subject()).contains("وصلة");
        assertThat(sent.get(0).text()).contains("Sara").contains(LINK).contains("48");
        assertThat(sent.get(0).html()).contains("dir=\"rtl\"").contains("Sara");
        assertThat(sent.get(1).subject()).isEqualTo("Confirm your email for Wasla");
        assertThat(sent.get(1).text()).contains("Sara").contains(LINK).contains("48 hours");
        assertThat(sent.get(1).html()).contains("dir=\"ltr\"").contains("href=\"" + LINK + "\"");
    }

    @Test
    void sendsThePasswordResetEmailInTheUsersLanguage() {
        TemplatedAccountMailer mailer = mailer(recording);

        mailer.sendPasswordReset(user(UiLocale.en), RESET_LINK);
        mailer.sendPasswordReset(user(UiLocale.ar), RESET_LINK);
        mailer.sendPasswordReset(user(UiLocale.ckb), RESET_LINK);

        assertThat(sent).hasSize(3);
        assertThat(sent).allSatisfy(email -> {
            assertThat(email.to()).isEqualTo("sara@example.com");
            assertThat(email.text()).contains("Sara").contains(RESET_LINK);
            assertThat(email.html()).contains("href=\"" + RESET_LINK + "\"");
        });
        assertThat(sent.get(0).subject()).isEqualTo("Reset your Wasla password");
        assertThat(sent.get(0).html()).contains("dir=\"ltr\"");
        assertThat(sent.get(1).subject()).isEqualTo("إعادة تعيين كلمة المرور في وصلة");
        assertThat(sent.get(1).html()).contains("dir=\"rtl\"");
        assertThat(sent.get(2).subject()).isEqualTo("وشەی نهێنیی وەسڵە نوێ بکەرەوە");
        assertThat(sent.get(2).html()).contains("dir=\"rtl\"");
    }

    @Test
    void nothingIsRenderedOrSentOnTheCallingThread() {
        List<Runnable> queued = new ArrayList<>();
        TemplatedAccountMailer mailer = new TemplatedAccountMailer(templates(), recording, queued::add);

        mailer.sendPasswordReset(user(UiLocale.en), RESET_LINK);

        assertThat(sent).isEmpty();
        assertThat(queued).hasSize(1);
        queued.getFirst().run();
        assertThat(sent).hasSize(1);
    }

    @Test
    void aSendingFailureIsLoggedWithoutTheLinkAndDoesNotPropagate(CapturedOutput output) {
        EmailSender failing = (to, subject, text, html) -> {
            throw new MailSendException("Resend did not accept the email after 3 attempts: HTTP 500");
        };

        assertThatCode(() -> mailer(failing).sendEmailVerification(user(UiLocale.ckb), LINK)).doesNotThrowAnyException();

        assertThat(output.getAll()).contains("Email 'verify' not sent").contains("HTTP 500");
        assertThat(output.getAll()).doesNotContain("live-token-abc").doesNotContain("sara@example.com");
    }

    @Test
    void aRenderingFailureIsLoggedAndDoesNotPropagate(CapturedOutput output) {
        // No messages at all, so rendering fails with NoSuchMessageException.
        TemplatedAccountMailer mailer = new TemplatedAccountMailer(
                new EmailTemplates(new StaticMessageSource()), recording, new SyncTaskExecutor());

        assertThatCode(() -> mailer.sendPasswordReset(user(UiLocale.en), RESET_LINK)).doesNotThrowAnyException();

        assertThat(sent).isEmpty();
        assertThat(output.getAll()).contains("Email 'reset' not sent").contains("NoSuchMessageException");
        assertThat(output.getAll()).doesNotContain("live-token-xyz");
    }

    @Test
    void aFullQueueDropsTheEmailWithAWarningAndDoesNotPropagate(CapturedOutput output) {
        TaskExecutor full = task -> {
            throw new TaskRejectedException("queue full");
        };
        TemplatedAccountMailer mailer = new TemplatedAccountMailer(templates(), recording, full);

        assertThatCode(() -> mailer.sendPasswordReset(user(UiLocale.en), RESET_LINK)).doesNotThrowAnyException();

        assertThat(sent).isEmpty();
        assertThat(output.getAll()).contains("Email 'reset' dropped: the mail queue is full. user=");
        assertThat(output.getAll()).doesNotContain("live-token-xyz").doesNotContain("sara@example.com");
    }
}
