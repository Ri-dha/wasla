package iq.wasla.profiles;

import iq.wasla.accounts.AccountCreatedHook;
import iq.wasla.accounts.User;
import iq.wasla.accounts.UserRole;

import org.springframework.stereotype.Component;

/** Every brand account gets its profile at sign-up, named after the account (PRD A4). */
@Component
class BrandProfileSignupHook implements AccountCreatedHook {

    private final BrandProfileRepository profiles;

    BrandProfileSignupHook(BrandProfileRepository profiles) {
        this.profiles = profiles;
    }

    @Override
    public void onAccountCreated(User user) {
        if (user.getRole() == UserRole.BRAND) {
            profiles.save(new BrandProfile(user.getId(), user.getDisplayName()));
        }
    }
}
