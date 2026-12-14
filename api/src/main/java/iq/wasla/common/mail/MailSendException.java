package iq.wasla.common.mail;

/** An email was not accepted by the provider. The message never holds the email body or a secret. */
public class MailSendException extends RuntimeException {

    public MailSendException(String message) {
        super(message);
    }
}
