package iq.wasla.common.mail;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Sends nothing and logs only that an email was skipped: no recipient, subject or body. */
class NoopEmailSender implements EmailSender {

    private static final Logger log = LoggerFactory.getLogger(NoopEmailSender.class);

    @Override
    public void send(String to, String subject, String textBody, String htmlBody) {
        log.warn("Email not sent: no mail provider is configured");
    }
}
