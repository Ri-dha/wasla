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
    private static final String DASHBOARD_LINK = "http://localhost:3000/ar/dashboard";
    private static final String PROFILE_LINK = "http://localhost:3000/ar/profile";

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

    /** FR-04: the approval email, in en, ar and ckb, opens the dashboard. */
    @Test
    void sendsTheDocumentApprovedEmailInTheUsersLanguage() {
        TemplatedAccountMailer mailer = mailer(recording);

        mailer.sendDocumentApproved(user(UiLocale.en), DASHBOARD_LINK);
        mailer.sendDocumentApproved(user(UiLocale.ar), DASHBOARD_LINK);
        mailer.sendDocumentApproved(user(UiLocale.ckb), DASHBOARD_LINK);

        assertThat(sent).hasSize(3);
        assertThat(sent).allSatisfy(email -> {
            assertThat(email.to()).isEqualTo("sara@example.com");
            assertThat(email.text()).contains("Sara").contains(DASHBOARD_LINK).doesNotContain("{");
            assertThat(email.html()).contains("href=\"" + DASHBOARD_LINK + "\"").doesNotContain("<blockquote")
                    .doesNotContain("{");
        });
        assertThat(sent.get(0).subject()).isEqualTo("Your Wasla account is approved");
        assertThat(sent.get(0).text()).contains("publish campaigns or apply");
        assertThat(sent.get(0).html()).contains("dir=\"ltr\"").doesNotContain("dir=\"rtl\"");
        assertThat(sent.get(1).subject()).isEqualTo("تمت الموافقة على حسابك في وصلة");
        assertThat(sent.get(1).text()).contains("نشر الحملات أو التقديم عليها");
        assertThat(sent.get(1).html()).contains("<html lang=\"ar\" dir=\"rtl\">");
        assertThat(sent.get(2).subject()).isEqualTo("هەژمارەکەت لە وەسڵە پەسەند کرا");
        assertThat(sent.get(2).text()).contains("کەمپەین");
        assertThat(sent.get(2).html()).contains("<html lang=\"ckb\" dir=\"rtl\">");
    }

    /** FR-04: the rejection email, in en, ar and ckb, carries the admin's note and opens the profile page. */
    @Test
    void sendsTheDocumentRejectedEmailInTheUsersLanguage() {
        TemplatedAccountMailer mailer = mailer(recording);
        String note = "The licence expired in 2024.";

        mailer.sendDocumentRejected(user(UiLocale.en), note, PROFILE_LINK);
        mailer.sendDocumentRejected(user(UiLocale.ar), note, PROFILE_LINK);
        mailer.sendDocumentRejected(user(UiLocale.ckb), note, PROFILE_LINK);

        assertThat(sent).hasSize(3);
        assertThat(sent).allSatisfy(email -> {
            assertThat(email.to()).isEqualTo("sara@example.com");
            assertThat(email.text()).contains("Sara").contains("\n\n" + note + "\n\n").contains(PROFILE_LINK)
                    .doesNotContain("{");
            assertThat(email.html()).contains("href=\"" + PROFILE_LINK + "\"").contains(">" + note + "</blockquote>")
                    .doesNotContain("{");
        });
        assertThat(sent.get(0).subject()).isEqualTo("Your Wasla document was not accepted");
        assertThat(sent.get(0).text()).contains("could not accept it").contains("Upload a new document");
        assertThat(sent.get(0).html()).contains("<html lang=\"en\" dir=\"ltr\">");
        assertThat(sent.get(1).subject()).isEqualTo("لم يُقبل مستندك في وصلة");
        assertThat(sent.get(1).text()).contains("رفع مستند جديد");
        assertThat(sent.get(1).html()).contains("<html lang=\"ar\" dir=\"rtl\">");
        assertThat(sent.get(2).subject()).isEqualTo("بەڵگەنامەکەت لە وەسڵە پەسەند نەکرا");
        assertThat(sent.get(2).text()).contains("بارکردنی بەڵگەنامەیەکی نوێ");
        assertThat(sent.get(2).html()).contains("<html lang=\"ckb\" dir=\"rtl\">");
    }

    /** FR-04: the note is the admin's free text, so it is escaped in HTML and keeps its line breaks. */
    @Test
    void theRejectionNoteIsEscapedAndKeepsItsLineBreaks() {
        String note = "  <img src=x onerror=alert(1)> & \"more\"\r\nSecond line {link} 100%\n\nLast line  ";

        mailer(recording).sendDocumentRejected(user(UiLocale.en), note, PROFILE_LINK);

        Sent email = sent.getFirst();
        assertThat(email.html()).doesNotContain("<img").contains(
                ">&lt;img src=x onerror=alert(1)&gt; &amp; &quot;more&quot;<br>\nSecond line {link} 100%<br>\n<br>\nLast line</blockquote>");
        assertThat(email.text())
                .contains("\n\n<img src=x onerror=alert(1)> & \"more\"\nSecond line {link} 100%\n\nLast line\n\n");
    }

    /** FR-04: a note in another language or direction is isolated, so it cannot reorder the text around it. */
    @Test
    void theRejectionNoteIsIsolatedFromTheLayoutDirection() {
        String arabicNote = "الرخصة منتهية الصلاحية \u202E";

        mailer(recording).sendDocumentRejected(user(UiLocale.en), arabicNote, PROFILE_LINK);
        mailer(recording).sendDocumentRejected(user(UiLocale.ar), "The licence expired.", PROFILE_LINK);

        assertThat(sent).allSatisfy(email -> assertThat(email.html())
                .containsPattern("<blockquote dir=\"auto\" style=\"[^\"]*unicode-bidi:isolate;[^\"]*\">"));
        assertThat(sent.get(0).html()).contains("<html lang=\"en\" dir=\"ltr\">").contains("الرخصة منتهية الصلاحية");
        assertThat(sent.get(1).html()).contains("<html lang=\"ar\" dir=\"rtl\">")
                .contains(">The licence expired.</blockquote>");
    }

    @Test
    void aRejectionWithoutANoteIsStillSent() {
        mailer(recording).sendDocumentRejected(user(UiLocale.en), null, PROFILE_LINK);

        assertThat(sent).hasSize(1);
        assertThat(sent.getFirst().html()).doesNotContain("<blockquote").contains("href=\"" + PROFILE_LINK + "\"");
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
