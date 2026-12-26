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

    /** The link opens forgot-password, for someone who did not change it themselves. */
    void sendPasswordChanged(User user, String link);

    /** To the new address. The link carries a live token: implementations must never log it in prod. */
    void sendEmailChangeConfirmation(User user, String newEmail, String link);

    /** To the address the account still has; the link opens Settings. */
    void sendEmailChangeRequested(User user, String newEmail, String link);

    /** To the address the account had; the account's row no longer holds it. The link opens the home page. */
    void sendAccountDeleted(String email, String name, UiLocale locale, String link);
}
