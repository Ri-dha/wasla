package iq.wasla.common.mail;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Development sender: writes the plain-text email to the log instead of sending it, so links can
 * be copied from the API's console. Never created in the prod profile (see {@link MailConfig}).
 */
class LoggingEmailSender implements EmailSender {

    private static final Logger log = LoggerFactory.getLogger(LoggingEmailSender.class);

    @Override
    public void send(String to, String subject, String textBody, String htmlBody) {
        log.info("Email (not sent, log provider) to={} subject=\"{}\" body=\"{}\"", to, subject, textBody);
    }
}
