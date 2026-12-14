package iq.wasla.accounts;

import iq.wasla.accounts.AuthDtos.UserView;
import iq.wasla.common.security.CurrentUser;
import iq.wasla.common.web.ApiException;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** The signed-in user's own account. Reads run under row-level security as that user. */
@RestController
class MeController {

    private final UserRepository users;

    MeController(UserRepository users) {
        this.users = users;
    }

    @GetMapping("/api/v1/me")
    UserView me() {
        return users.findById(CurrentUser.id())
                .map(UserView::of)
                .orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED, "invalid_session", "Please sign in again"));
    }
}
