package iq.wasla.accounts;

/** Sends account emails. Resend (SRS EI-05) will implement this; until then they are logged. */
public interface AccountMailer {

    void sendEmailVerification(User user, String link);
}
