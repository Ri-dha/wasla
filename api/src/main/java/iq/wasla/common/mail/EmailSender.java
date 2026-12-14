package iq.wasla.common.mail;

/** Delivers one email. Implementations are chosen by {@code wasla.mail.provider}. */
public interface EmailSender {

    /**
     * @param to       recipient address
     * @param subject  subject line
     * @param textBody plain-text body, always present
     * @param htmlBody HTML body, or null to send plain text only
     * @throws MailSendException when the email could not be handed to the provider
     */
    void send(String to, String subject, String textBody, String htmlBody);
}
