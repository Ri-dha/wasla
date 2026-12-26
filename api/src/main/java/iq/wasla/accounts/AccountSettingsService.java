package iq.wasla.accounts;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import iq.wasla.accounts.AuthDtos.UserView;
import iq.wasla.common.audit.AuditLogService;
import iq.wasla.common.ratelimit.RateLimiter;
import iq.wasla.common.rls.RlsContext;
import iq.wasla.common.security.WaslaSecurityProperties;
import iq.wasla.common.web.ApiException;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * THE-38 N-08, FR-30, NFR-05: the signed-in user's language, password and email address. The
 * password and the address change as system code, after the current password has been checked:
 * a user's own session may not write those columns (V032).
 */
@Service
class AccountSettingsService {

    private final UserRepository users;
    private final RefreshTokenRepository refreshTokens;
    private final PasswordResetTokenRepository passwordResetTokens;
    private final PasswordEncoder passwordEncoder;
    private final AccountMailer mailer;
    private final AuditLogService audit;
    private final RateLimiter rateLimiter;
    private final TransactionTemplate tx;
    private final WaslaSecurityProperties properties;
    private final Clock clock;

    AccountSettingsService(UserRepository users, RefreshTokenRepository refreshTokens,
            PasswordResetTokenRepository passwordResetTokens, PasswordEncoder passwordEncoder, AccountMailer mailer,
            AuditLogService audit, RateLimiter rateLimiter, TransactionTemplate tx, WaslaSecurityProperties properties,
            Clock clock) {
        this.users = users;
        this.refreshTokens = refreshTokens;
        this.passwordResetTokens = passwordResetTokens;
        this.passwordEncoder = passwordEncoder;
        this.mailer = mailer;
        this.audit = audit;
        this.rateLimiter = rateLimiter;
        this.tx = tx;
        this.properties = properties;
        this.clock = clock;
    }

    /** {@code refreshToken} is the raw token of the one session that goes on. */
    record PasswordChanged(UserView user, String refreshToken) {
    }

    UserView setLocale(UUID userId, UiLocale locale) {
        return tx.execute(s -> {
            User user = users.findById(userId).orElseThrow(AccountSettingsService::invalidSession);
            user.setLocale(locale);
            return UserView.of(users.saveAndFlush(user));
        });
    }

    PasswordChanged changePassword(UUID userId, String currentPassword, String newPassword) {
        rateLimiter.check("password:user:" + userId, 10, Duration.ofMinutes(15));
        String newHash = passwordEncoder.encode(newPassword);
        record Changed(User user, String refreshToken) {
        }
        Changed changed = RlsContext.asSystem(tx, () -> {
            User user = active(userId);
            requirePassword(user, currentPassword);
            Instant now = clock.instant();
            user.changePassword(newHash, now);
            // Deleted, not revoked: a signed-out device that tries its old token must not end this session too.
            refreshTokens.deleteAllForUser(userId);
            passwordResetTokens.markAllUsedForUser(userId, now);
            String raw = Tokens.newToken();
            refreshTokens.save(new RefreshToken(userId, Tokens.hash(raw), now.plus(properties.refreshTokenTtl())));
            audit.record("user", userId, "password_changed", null, null);
            return new Changed(users.saveAndFlush(user), raw);
        });
        mailer.sendPasswordChanged(changed.user(), webLink(changed.user(), "forgot-password"));
        return new PasswordChanged(UserView.of(changed.user()), changed.refreshToken());
    }

    /** Asking again replaces the pending address and its link. */
    UserView requestEmailChange(UUID userId, String rawEmail, String password) {
        rateLimiter.check("email-change:user:" + userId, 5, Duration.ofHours(1));
        String email = AuthService.normalise(rawEmail);
        String token = Tokens.newToken();
        User user = RlsContext.asSystem(tx, () -> {
            User found = active(userId);
            requirePassword(found, password);
            if (email.equalsIgnoreCase(found.getEmail())) {
                throw ApiException.invalidField("email", "This is already your email address");
            }
            if (users.findByEmailIgnoreCase(email).isPresent()) {
                throw emailTaken();
            }
            found.requestEmailChange(email, Tokens.hash(token), clock.instant().plus(AuthService.VERIFICATION_TTL));
            audit.record("user", userId, "email_change_requested", null, null);
            return users.saveAndFlush(found);
        });
        mailer.sendEmailChangeConfirmation(user, email, webLink(user, "confirm-email") + "?token="
                + URLEncoder.encode(token, StandardCharsets.UTF_8));
        mailer.sendEmailChangeRequested(user, email, webLink(user, "settings"));
        return UserView.of(user);
    }

    /** The link works once, within 48 hours, and only while nobody else has taken the address. */
    UserView confirmEmailChange(String rawToken) {
        String hash = Tokens.hash(rawToken);
        try {
            return UserView.of(RlsContext.asSystem(tx, () -> {
                Instant now = clock.instant();
                User user = users.findByPendingEmailTokenHashForUpdate(hash)
                        .filter(found -> found.getStatus() == UserStatus.ACTIVE && found.hasUsablePendingEmail(now))
                        .orElseThrow(() -> new ApiException(HttpStatus.BAD_REQUEST, "invalid_token",
                                "This link is invalid or has expired"));
                if (users.findByEmailIgnoreCase(user.getPendingEmail()).isPresent()) {
                    throw emailTaken();
                }
                user.confirmEmailChange(now);
                // A reset link mailed to the old address must not outlive it.
                passwordResetTokens.markAllUsedForUser(user.getId(), now);
                audit.recordAsSystem("user", user.getId(), "email_changed", null, null);
                return users.saveAndFlush(user);
            }));
        } catch (DataIntegrityViolationException e) {
            throw emailTaken();
        }
    }

    /** Call inside a system transaction: the row is locked for the change. */
    private User active(UUID userId) {
        User user = users.findByIdForUpdate(userId).orElseThrow(AccountSettingsService::invalidSession);
        if (user.getStatus() != UserStatus.ACTIVE) {
            throw new ApiException(HttpStatus.FORBIDDEN, "account_suspended", "This account is suspended");
        }
        return user;
    }

    void requirePassword(User user, String password) {
        if (user.getPasswordHash() == null || !passwordEncoder.matches(password, user.getPasswordHash())) {
            // 403, not 401: the session is fine, the password typed into the form is not.
            throw new ApiException(HttpStatus.FORBIDDEN, "invalid_credentials", "Wrong password");
        }
    }

    private String webLink(User user, String page) {
        return properties.webBaseUrl() + "/" + user.getLocale().name() + "/" + page;
    }

    private static ApiException emailTaken() {
        return new ApiException(HttpStatus.CONFLICT, "email_taken", "An account with this email already exists");
    }

    static ApiException invalidSession() {
        return new ApiException(HttpStatus.UNAUTHORIZED, "invalid_session", "Please sign in again");
    }
}
