package iq.wasla.common.mail;

/** One email ready to hand to an {@link EmailSender}. */
public record RenderedEmail(String subject, String textBody, String htmlBody) {
}
