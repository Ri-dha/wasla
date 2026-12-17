package iq.wasla.profiles;

import iq.wasla.accounts.AccountCreatedHook;
import iq.wasla.accounts.User;
import iq.wasla.accounts.UserRole;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** Every new creator account gets its profile, with the public handle made once from the sign-up name. */
@Component
class CreatorAccountHook implements AccountCreatedHook {

    private final CreatorProfileRepository profiles;
    private final JdbcTemplate jdbc;

    CreatorAccountHook(CreatorProfileRepository profiles, JdbcTemplate jdbc) {
        this.profiles = profiles;
        this.jdbc = jdbc;
    }

    @Override
    public void onAccountCreated(User user) {
        if (user.getRole() != UserRole.CREATOR) {
            return;
        }
        String handle = jdbc.queryForObject("select app.new_creator_handle(?)", String.class, user.getDisplayName());
        profiles.saveAndFlush(new CreatorProfile(user.getId(), user.getDisplayName(), handle));
    }
}
