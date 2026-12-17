package iq.wasla.accounts;

/**
 * Called by sign-up for every new brand or creator, inside the sign-up transaction and its system
 * row-level security context, after the user row is saved. Throwing rolls the whole sign-up back.
 */
public interface AccountCreatedHook {

    void onAccountCreated(User user);
}
