package iq.wasla.deals;

/**
 * One difference from the version before. {@code field} is price, revisions, usageRights,
 * deliverables, deliverableDueDate or payments; {@code from} and {@code to} are the two values as
 * text (for deliverables and payments, how many there are); {@code subject} names the deliverable
 * whose date moved, and is null otherwise.
 */
public record TermsChangeView(String field, String from, String to, String subject) {

    static TermsChangeView of(String field, Object from, Object to) {
        return new TermsChangeView(field, String.valueOf(from), String.valueOf(to), null);
    }
}
