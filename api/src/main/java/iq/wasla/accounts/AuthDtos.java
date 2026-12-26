package iq.wasla.accounts;

import java.time.Instant;
import java.util.UUID;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** Request and response bodies for /api/v1/auth and /api/v1/me. */
public final class AuthDtos {

    private AuthDtos() {
    }

    public record SignupRequest(
            @NotBlank @Email @Size(max = 254) String email,
            @NotBlank @Size(min = 8, max = 128) String password,
            @NotNull UserRole role,
            @NotBlank @Size(max = 120) String displayName,
            UiLocale locale) {
    }

    public record LoginRequest(
            @NotBlank @Email @Size(max = 254) String email,
            @NotBlank @Size(max = 128) String password) {
    }

    public record VerifyEmailRequest(@NotBlank @Size(max = 128) String token) {
    }

    public record ForgotPasswordRequest(@NotBlank @Email @Size(max = 254) String email) {
    }

    public record ResetPasswordRequest(
            @NotBlank @Size(max = 128) String token,
            @NotBlank @Size(min = 8, max = 128) String password) {
    }

    public record UserView(
            UUID id,
            String email,
            String displayName,
            UserRole role,
            UiLocale locale,
            boolean emailVerified,
            ReviewStatus reviewStatus,
            Instant createdAt,
            Instant passwordChangedAt,
            String pendingEmail) {

        static UserView of(User user) {
            return new UserView(user.getId(), user.getEmail(), user.getDisplayName(), user.getRole(),
                    user.getLocale(), user.isEmailVerified(), user.getReviewStatus(), user.getCreatedAt(),
                    user.getPasswordChangedAt(), user.getPendingEmail());
        }
    }

    public record LocaleRequest(@NotNull UiLocale locale) {
    }

    public record ChangePasswordRequest(
            @NotBlank @Size(max = 128) String currentPassword,
            @NotBlank @Size(min = 8, max = 128) String newPassword) {
    }

    public record ChangeEmailRequest(
            @NotBlank @Email @Size(max = 254) String email,
            @NotBlank @Size(max = 128) String password) {
    }

    public record DeleteAccountRequest(@NotBlank @Size(max = 128) String password) {
    }

    /** What deleting the account would close; {@code activeDeals} above zero refuses the deletion. */
    public record DeletePreview(long activeDeals, long openCampaigns, long draftCampaigns, long applicantsToReject,
            long invitationsToWithdraw, long applicationsToWithdraw, long invitationsToDecline) {
    }

    public record AuthResponse(String accessToken, long expiresIn, UserView user) {
    }
}
