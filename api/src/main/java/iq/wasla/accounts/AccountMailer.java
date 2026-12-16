package iq.wasla.accounts;

/** Sends account emails. {@link TemplatedAccountMailer} renders them and hands them to the mail sender. */
public interface AccountMailer {

    void sendEmailVerification(User user, String link);

    /** The link carries a live password reset token: implementations must never log it in prod. */
    void sendPasswordReset(User user, String link);

    /** The link opens the dashboard. */
    void sendDocumentApproved(User user, String link);

    /** The note is the admin's, shown as written; the link opens the profile page, where a new document is uploaded. */
    void sendDocumentRejected(User user, String note, String link);
}
