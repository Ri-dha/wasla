package iq.wasla.accounts;

/** Sends account emails. {@link TemplatedAccountMailer} renders them and hands them to the mail sender. */
public interface AccountMailer {

    void sendEmailVerification(User user, String link);
}
