package iq.wasla.accounts;

import java.util.UUID;

import iq.wasla.common.web.ApiException;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

/** FR-02: what an account must have before it may publish a campaign or apply to one. */
@Component
public class AccountGate {

    private final UserRepository users;

    AccountGate(UserRepository users) {
        this.users = users;
    }

    /** Call as the signed-in user: the row is read under their row-level security. */
    public void requireVerifiedAndApproved(UUID userId) {
        User user = users.findById(userId).orElseThrow(
                () -> new ApiException(HttpStatus.UNAUTHORIZED, "invalid_session", "Please sign in again"));
        if (user.getStatus() == UserStatus.SUSPENDED) {
            throw forbidden("account_suspended", "This account is suspended");
        }
        if (!user.isEmailVerified()) {
            throw forbidden("email_unverified", "Verify your email address first");
        }
        switch (user.getReviewStatus()) {
            case PENDING -> throw forbidden("review_pending", "Your account is still being reviewed");
            case REJECTED -> throw forbidden("review_rejected", "Your document was rejected; send a new one");
            case APPROVED -> {
            }
        }
    }

    private static ApiException forbidden(String code, String message) {
        return new ApiException(HttpStatus.FORBIDDEN, code, message);
    }
}
