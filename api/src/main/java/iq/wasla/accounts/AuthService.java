package iq.wasla.accounts;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import iq.wasla.accounts.AuthDtos.LoginRequest;
import iq.wasla.accounts.AuthDtos.SignupRequest;
import iq.wasla.accounts.AuthDtos.UserView;
import iq.wasla.common.ratelimit.RateLimiter;
import iq.wasla.common.rls.RlsContext;
import iq.wasla.common.security.WaslaSecurityProperties;
import iq.wasla.common.web.ApiException;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;

/**
 * Sign-up, login, refresh-token rotation, logout, email verification and password reset
 * (FR-01, FR-02, NFR-05). These run before a user is known, so they use {@link RlsContext#asSystem}.
 */
@Service
public class AuthService {

    static final Duration VERIFICATION_TTL = Duration.ofHours(48);
    static final Duration PASSWORD_RESET_TTL = Duration.ofHours(1);

    private final UserRepository users;
    private final RefreshTokenRepository refreshTokens;
    private final EmailVerificationTokenRepository verificationTokens;
    private final PasswordResetTokenRepository passwordResetTokens;
    private final PasswordEncoder passwordEncoder;
    private final AccessTokenIssuer accessTokens;
    private final AccountMailer mailer;
    private final AccountDocumentService documents;
    private final List<AccountCreatedHook> accountCreatedHooks;
    private final RateLimiter rateLimiter;
    private final TransactionTemplate tx;
    private final WaslaSecurityProperties properties;
    private final Clock clock;
    private final String dummyHash;

    AuthService(UserRepository users, RefreshTokenRepository refreshTokens,
            EmailVerificationTokenRepository verificationTokens,
            PasswordResetTokenRepository passwordResetTokens, PasswordEncoder passwordEncoder,
            AccessTokenIssuer accessTokens, AccountMailer mailer, AccountDocumentService documents,
            List<AccountCreatedHook> accountCreatedHooks, RateLimiter rateLimiter, TransactionTemplate tx, WaslaSecurityProperties properties, Clock clock) {
        this.users = users;
        this.refreshTokens = refreshTokens;
        this.verificationTokens = verificationTokens;
        this.passwordResetTokens = passwordResetTokens;
        this.passwordEncoder = passwordEncoder;
        this.accessTokens = accessTokens;
        this.mailer = mailer;
        this.documents = documents;
        this.accountCreatedHooks = accountCreatedHooks;
        this.rateLimiter = rateLimiter;
        this.tx = tx;
        this.properties = properties;
        this.clock = clock;
        this.dummyHash = passwordEncoder.encode(Tokens.newToken());
    }

    /** A signed-in session: the access token, the raw refresh token for the cookie, and the user. */
    public record Session(String accessToken, long expiresIn, String refreshToken, UserView user) {
    }

    /**
     * The user, the document, whatever the {@link AccountCreatedHook}s add and the tokens are written
     * in one transaction, so a refused document, a failing hook or a taken email leaves no account,
     * no file and no stored object behind.
     */
    public Session signup(SignupRequest request, MultipartFile document, String clientIp) {
        rateLimiter.check("signup:ip:" + clientIp, 10, Duration.ofHours(1));
        if (request.role() == UserRole.ADMIN) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "role_not_allowed", "Choose Brand or Creator");
        }
        AccountDocumentService.requirePresent(document);
        String email = normalise(request.email());
        String passwordHash = passwordEncoder.encode(request.password());
        UiLocale locale = request.locale() == null ? UiLocale.ar : request.locale();

        record Created(User user, String refreshToken, String verificationToken) {
        }
        Created created;
        try {
            created = RlsContext.asSystem(tx, () -> {
                if (users.findByEmailIgnoreCase(email).isPresent()) {
                    throw emailTaken();
                }
                User user = users.saveAndFlush(
                        new User(email, passwordHash, request.role(), request.displayName().strip(), locale));
                documents.attach(user, document);
                accountCreatedHooks.forEach(hook -> hook.onAccountCreated(user));
                return new Created(user, issueRefreshToken(user.getId()), issueVerificationToken(user.getId()));
            });
        } catch (DataIntegrityViolationException e) {
            // Two sign-ups with one email at the same moment; a hook's own constraint is not this.
            if (String.valueOf(e.getMostSpecificCause().getMessage()).contains("users_email_lower_key")) {
                throw emailTaken();
            }
            throw e;
        }
        mailer.sendEmailVerification(created.user(), verificationLink(created.user(), created.verificationToken()));
        return session(created.user(), created.refreshToken());
    }

    public Session login(LoginRequest request, String clientIp) {
        String email = normalise(request.email());
        rateLimiter.check("login:ip:" + clientIp, 30, Duration.ofMinutes(15));
        rateLimiter.check("login:email:" + email, 10, Duration.ofMinutes(15));

        User user = RlsContext.asSystem(tx, () -> users.findByEmailIgnoreCase(email).orElse(null));
        String hash = user == null || user.getPasswordHash() == null ? dummyHash : user.getPasswordHash();
        boolean matches = passwordEncoder.matches(request.password(), hash);
        if (user == null || user.getPasswordHash() == null || !matches) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "invalid_credentials", "Wrong email or password");
        }
        if (user.getStatus() == UserStatus.SUSPENDED) {
            throw new ApiException(HttpStatus.FORBIDDEN, "account_suspended", "This account is suspended");
        }
        if (user.getStatus() != UserStatus.ACTIVE) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "invalid_credentials", "Wrong email or password");
        }
        String refreshToken = RlsContext.asSystem(tx, () -> issueRefreshToken(user.getId()));
        return session(user, refreshToken);
    }

    /**
     * Rotates a refresh token. Presenting a token that was already rotated or revoked means it
     * may have been stolen, so every session of that user is revoked.
     *
     * <p>The token row is locked for the rotation, so two requests with the same token cannot
     * both rotate it: the second waits for the first to commit and then reads a revoked token.
     *
     * <p>Decision: that second request is treated like any other replay. There is no grace
     * period for a token that rotation revoked a moment ago, so of two simultaneous refreshes
     * one gets 200 and the other gets 401 and revokes every session of the user, including the
     * one the first request just received; the user signs in again. A grace period would hand a
     * thief who replays a stolen token quickly the same benefit of the doubt, and it is not
     * needed: the website serialises its refresh calls, so an honest client never sends two at
     * once.
     */
    public Session refresh(String rawToken) {
        if (rawToken == null || rawToken.isBlank()) {
            throw invalidSession();
        }
        String hash = Tokens.hash(rawToken);
        Instant now = clock.instant();

        record Rotated(User user, String refreshToken) {
        }
        Rotated rotated = RlsContext.asSystem(tx, () -> {
            RefreshToken token = refreshTokens.findByTokenHashForUpdate(hash).orElse(null);
            if (token == null || token.isExpired(now)) {
                return null;
            }
            if (token.isRevoked()) {
                refreshTokens.revokeAllForUser(token.getUserId(), now);
                return null;
            }
            User user = users.findById(token.getUserId()).orElse(null);
            if (user == null || user.getStatus() != UserStatus.ACTIVE) {
                token.revoke(now);
                return null;
            }
            token.revoke(now);
            return new Rotated(user, issueRefreshToken(user.getId()));
        });
        if (rotated == null) {
            throw invalidSession();
        }
        return session(rotated.user(), rotated.refreshToken());
    }

    public void logout(String rawToken) {
        if (rawToken == null || rawToken.isBlank()) {
            return;
        }
        String hash = Tokens.hash(rawToken);
        RlsContext.asSystem(tx, () -> refreshTokens.findByTokenHash(hash).ifPresent(t -> t.revoke(clock.instant())));
    }

    public UserView verifyEmail(String rawToken) {
        String hash = Tokens.hash(rawToken);
        Instant now = clock.instant();
        User user = RlsContext.asSystem(tx, () -> {
            EmailVerificationToken token = verificationTokens.findByTokenHash(hash).orElse(null);
            if (token == null || !token.isUsable(now)) {
                return null;
            }
            token.markUsed(now);
            User u = users.findById(token.getUserId()).orElseThrow();
            u.markEmailVerified(now);
            return u;
        });
        if (user == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "invalid_token", "This link is invalid or has expired");
        }
        return UserView.of(user);
    }

    public void resendVerification(UUID userId) {
        rateLimiter.check("verify:user:" + userId, 5, Duration.ofHours(1));
        record Pending(User user, String token) {
        }
        Pending pending = RlsContext.asSystem(tx, () -> {
            User user = users.findById(userId).orElseThrow(this::invalidSession);
            if (user.isEmailVerified()) {
                throw new ApiException(HttpStatus.CONFLICT, "already_verified", "Email is already verified");
            }
            return new Pending(user, issueVerificationToken(userId));
        });
        mailer.sendEmailVerification(pending.user(), verificationLink(pending.user(), pending.token()));
    }

    /**
     * Mails a reset link valid for one hour, if the email belongs to an active account. Unknown
     * and suspended accounts get no mail and no error, and the rate limits count every request,
     * so the caller cannot tell whether an account exists (FR-02, NFR-05).
     */
    public void forgotPassword(String rawEmail, String clientIp) {
        String email = normalise(rawEmail);
        rateLimiter.check("forgot:ip:" + clientIp, 10, Duration.ofHours(1));
        rateLimiter.check("forgot:email:" + email, 3, Duration.ofHours(1));

        record Pending(User user, String token) {
        }
        Pending pending = RlsContext.asSystem(tx, () -> {
            User user = users.findByEmailIgnoreCase(email).orElse(null);
            if (user == null || user.getStatus() != UserStatus.ACTIVE) {
                return null;
            }
            String raw = Tokens.newToken();
            passwordResetTokens.save(
                    new PasswordResetToken(user.getId(), Tokens.hash(raw), clock.instant().plus(PASSWORD_RESET_TTL)));
            return new Pending(user, raw);
        });
        if (pending != null) {
            mailer.sendPasswordReset(pending.user(), passwordResetLink(pending.user(), pending.token()));
        }
    }

    /**
     * Sets a new password with an unused, unexpired reset token. The token and every other
     * reset link of that user stop working, and all the user's refresh tokens are revoked, so
     * whoever knew the old password is signed out everywhere (FR-02, NFR-05).
     */
    public void resetPassword(String rawToken, String newPassword, String clientIp) {
        rateLimiter.check("reset:ip:" + clientIp, 10, Duration.ofMinutes(15));
        String hash = Tokens.hash(rawToken);
        Instant now = clock.instant();

        boolean done = RlsContext.asSystem(tx, () -> {
            // The row lock makes "works once" hold for two requests that arrive together.
            PasswordResetToken token = passwordResetTokens.findByTokenHashForUpdate(hash).orElse(null);
            if (token == null || !token.isUsable(now)) {
                return false;
            }
            User user = users.findById(token.getUserId()).orElse(null);
            // Suspended after the link was mailed: same answer as a bad token, and the token stays unused.
            if (user == null || user.getStatus() != UserStatus.ACTIVE) {
                return false;
            }
            user.changePassword(passwordEncoder.encode(newPassword), now);
            token.markUsed(now);
            passwordResetTokens.markAllUsedForUser(user.getId(), now);
            refreshTokens.revokeAllForUser(user.getId(), now);
            return true;
        });
        if (!done) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "invalid_token", "This link is invalid or has expired");
        }
    }

    private String issueRefreshToken(UUID userId) {
        String raw = Tokens.newToken();
        refreshTokens.save(new RefreshToken(userId, Tokens.hash(raw), clock.instant().plus(properties.refreshTokenTtl())));
        return raw;
    }

    private String issueVerificationToken(UUID userId) {
        String raw = Tokens.newToken();
        verificationTokens.save(new EmailVerificationToken(userId, Tokens.hash(raw), clock.instant().plus(VERIFICATION_TTL)));
        return raw;
    }

    private Session session(User user, String refreshToken) {
        return new Session(accessTokens.issue(user), accessTokens.ttlSeconds(), refreshToken, UserView.of(user));
    }

    private String verificationLink(User user, String token) {
        return properties.webBaseUrl() + "/" + user.getLocale().name() + "/verify-email?token="
                + URLEncoder.encode(token, StandardCharsets.UTF_8);
    }

    private String passwordResetLink(User user, String token) {
        return properties.webBaseUrl() + "/" + user.getLocale().name() + "/reset-password?token="
                + URLEncoder.encode(token, StandardCharsets.UTF_8);
    }

    static String normalise(String email) {
        return email.strip().toLowerCase(Locale.ROOT);
    }

    private static ApiException emailTaken() {
        return new ApiException(HttpStatus.CONFLICT, "email_taken", "An account with this email already exists");
    }

    private ApiException invalidSession() {
        return new ApiException(HttpStatus.UNAUTHORIZED, "invalid_session", "Please sign in again");
    }
}
