package iq.wasla.accounts;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import iq.wasla.common.web.ApiException;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

/** FR-02: the gate in front of publishing a campaign and applying to one. */
class AccountGateTest {

    private final UserRepository users = mock(UserRepository.class);
    private final AccountGate gate = new AccountGate(users);
    private final UUID id = UUID.randomUUID();

    @Test
    @DisplayName("FR-02: a verified, approved, active account passes")
    void verifiedAndApprovedPasses() {
        given(true, ReviewStatus.APPROVED, false);

        assertThatCode(() -> gate.requireVerifiedAndApproved(id)).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("FR-02: an unverified email is refused first, whatever the review says")
    void unverifiedEmailComesFirst() {
        for (ReviewStatus review : ReviewStatus.values()) {
            given(false, review, false);
            assertRefused("email_unverified");
        }
    }

    @Test
    @DisplayName("FR-02: a verified account still in review is refused")
    void pendingReviewIsRefused() {
        given(true, ReviewStatus.PENDING, false);

        assertRefused("review_pending");
    }

    @Test
    @DisplayName("FR-02: a verified account whose document was rejected is refused")
    void rejectedReviewIsRefused() {
        given(true, ReviewStatus.REJECTED, false);

        assertRefused("review_rejected");
    }

    @Test
    @DisplayName("FR-04: a suspended account is refused before anything else")
    void suspendedIsRefused() {
        given(true, ReviewStatus.APPROVED, true);
        assertRefused("account_suspended");

        given(false, ReviewStatus.PENDING, true);
        assertRefused("account_suspended");
    }

    @Test
    @DisplayName("NFR-03: a user the caller cannot read is an invalid session")
    void unknownUserIsAnInvalidSession() {
        when(users.findById(id)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> gate.requireVerifiedAndApproved(id))
                .isInstanceOfSatisfying(ApiException.class, e -> {
                    assertThat(e.status()).isEqualTo(HttpStatus.UNAUTHORIZED);
                    assertThat(e.code()).isEqualTo("invalid_session");
                });
    }

    private void given(boolean verified, ReviewStatus review, boolean suspended) {
        User user = new User("gate@example.com", "hash", UserRole.CREATOR, "Gate", UiLocale.en);
        if (verified) {
            user.markEmailVerified(Instant.now());
        }
        user.review(review);
        if (suspended) {
            user.suspend();
        }
        when(users.findById(id)).thenReturn(Optional.of(user));
    }

    private void assertRefused(String code) {
        assertThatThrownBy(() -> gate.requireVerifiedAndApproved(id))
                .isInstanceOfSatisfying(ApiException.class, e -> {
                    assertThat(e.status()).isEqualTo(HttpStatus.FORBIDDEN);
                    assertThat(e.code()).isEqualTo(code);
                });
    }
}
