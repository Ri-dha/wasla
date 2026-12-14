package iq.wasla.common.mail;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * @param provider       which sender to use: {@code log}, {@code resend} or {@code none}
 * @param from           the From header, e.g. {@code Wasla <no-reply@example.com>}; from WASLA_MAIL_FROM
 * @param resendApiKey   Resend API key; from WASLA_RESEND_API_KEY
 * @param resendBaseUrl  Resend API root, overridable for tests
 * @param timeout        connect and read timeout of one attempt
 * @param retryBackoff   wait before the second attempt; doubled before the third
 * @param sendThreads    worker threads that send email off the request thread
 * @param sendQueue      emails that may wait for a worker; beyond this they are dropped
 * @param shutdownWait   how long shutdown waits for queued emails to go out
 */
@ConfigurationProperties("wasla.mail")
public record MailProperties(
        Provider provider,
        String from,
        String resendApiKey,
        String resendBaseUrl,
        Duration timeout,
        Duration retryBackoff,
        Integer sendThreads,
        Integer sendQueue,
        Duration shutdownWait) {

    public enum Provider {
        /** Write the email to the log instead of sending it. Never used in the prod profile. */
        LOG,
        /** Send through Resend (SRS EI-05). */
        RESEND,
        /** Send nothing and log only that an email was skipped. */
        NONE
    }

    public MailProperties {
        if (provider == null) {
            provider = Provider.NONE;
        }
        if (resendBaseUrl == null || resendBaseUrl.isBlank()) {
            resendBaseUrl = "https://api.resend.com";
        }
        if (timeout == null) {
            timeout = Duration.ofSeconds(5);
        }
        if (retryBackoff == null) {
            retryBackoff = Duration.ofMillis(500);
        }
        if (sendThreads == null || sendThreads < 1) {
            sendThreads = 2;
        }
        if (sendQueue == null || sendQueue < 0) {
            sendQueue = 100;
        }
        if (shutdownWait == null) {
            shutdownWait = Duration.ofSeconds(10);
        }
    }

    /** Keeps the API key out of logs and error messages. */
    @Override
    public String toString() {
        return "MailProperties[provider=" + provider + ", from=" + from + ", resendApiKey="
                + (resendApiKey == null || resendApiKey.isBlank() ? "<unset>" : "<set>")
                + ", resendBaseUrl=" + resendBaseUrl + ", timeout=" + timeout + ", retryBackoff=" + retryBackoff
                + ", sendThreads=" + sendThreads + ", sendQueue=" + sendQueue + ", shutdownWait=" + shutdownWait + "]";
    }
}
