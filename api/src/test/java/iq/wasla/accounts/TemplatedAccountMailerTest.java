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

/** FR-02: the verification email is written in the user's language and handed to the mail sender. */
@ExtendWith(OutputCaptureExtension.class)
class TemplatedAccountMailerTest {

    private static final String LINK = "http://localhost:3000/ar/verify-email?token=live-token-abc";

    record Sent(String to, String subject, String text, String html) {
    }

    private final List<Sent> sent = new ArrayList<>();

    private static ResourceBundleMessageSource messages() {
        ResourceBundleMessageSource source = new ResourceBundleMessageSource();
        source.setBasename("messages");
        source.setDefaultEncoding(StandardCharsets.UTF_8.name());
        source.setFallbackToSystemLocale(false);
        return source;
    }

    private static User user(UiLocale locale) {
        return new User("sara@example.com", "hash", UserRole.CREATOR, "Sara", locale);
    }

    @Test
    void sendsTheVerificationEmailInTheUsersLanguage() {
        EmailSender sender = (to, subject, text, html) -> sent.add(new Sent(to, subject, text, html));
        TemplatedAccountMailer mailer = new TemplatedAccountMailer(new EmailTemplates(messages()), sender);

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
    void aSendingFailureIsLoggedWithoutTheLinkAndDoesNotPropagate(CapturedOutput output) {
        EmailSender failing = (to, subject, text, html) -> {
            throw new MailSendException("Resend did not accept the email after 3 attempts: HTTP 500");
        };
        TemplatedAccountMailer mailer = new TemplatedAccountMailer(new EmailTemplates(messages()), failing);

        assertThatCode(() -> mailer.sendEmailVerification(user(UiLocale.ckb), LINK)).doesNotThrowAnyException();

        assertThat(output.getAll()).contains("Email 'verify' not sent").contains("HTTP 500");
        assertThat(output.getAll()).doesNotContain("live-token-abc").doesNotContain("sara@example.com");
    }
}
