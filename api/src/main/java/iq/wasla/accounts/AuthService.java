package iq.wasla.accounts;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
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

/**
 * Sign-up, login, refresh-token rotation, logout and email verification (FR-01, FR-02,
 * NFR-05). These run before a user is known, so they use {@link RlsContext#asSystem}.
 */
@Service
public class AuthService {

    static final Duration VERIFICATION_TTL = Duration.ofHours(48);

    private final UserRepository users;
    private final RefreshTokenRepository refreshTokens;
    private final EmailVerificationTokenRepository verificationTokens;
    private final PasswordEncoder passwordEncoder;
    private final AccessTokenIssuer accessTokens;
    private final AccountMailer mailer;
    private final RateLimiter rateLimiter;
    private final TransactionTemplate tx;
    private final WaslaSecurityProperties properties;
    private final Clock clock;
    private final String dummyHash;

    AuthService(UserRepository users, RefreshTokenRepository refreshTokens,
            EmailVerificationTokenRepository verificationTokens, PasswordEncoder passwordEncoder,
            AccessTokenIssuer accessTokens, AccountMailer mailer, RateLimiter rateLimiter,
            TransactionTemplate tx, WaslaSecurityProperties properties, Clock clock) {
        this.users = users;
        this.refreshTokens = refreshTokens;
        this.verificationTokens = verificationTokens;
        this.passwordEncoder = passwordEncoder;
        this.accessTokens = accessTokens;
        this.mailer = mailer;
        this.rateLimiter = rateLimiter;
        this.tx = tx;
        this.properties = properties;
        this.clock = clock;
        this.dummyHash = passwordEncoder.encode(Tokens.newToken());
    }

    /** A signed-in session: the access token, the raw refresh token for the cookie, and the user. */
    public record Session(String accessToken, long expiresIn, String refreshToken, UserView user) {
    }

    public Session signup(SignupRequest request, String clientIp) {
        rateLimiter.check("signup:ip:" + clientIp, 10, Duration.ofHours(1));
        if (request.role() == UserRole.ADMIN) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "role_not_allowed", "Choose Brand or Creator");
        }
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
                return new Created(user, issueRefreshToken(user.getId()), issueVerificationToken(user.getId()));
            });
        } catch (DataIntegrityViolationException e) {
            throw emailTaken();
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
        String refreshToken = RlsContext.asSystem(tx, () -> issueRefreshToken(user.getId()));
        return session(user, refreshToken);
    }

    /**
     * Rotates a refresh token. Presenting a token that was already rotated or revoked means it
     * may have been stolen, so every session of that user is revoked.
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
            RefreshToken token = refreshTokens.findByTokenHash(hash).orElse(null);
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

    private static String normalise(String email) {
        return email.strip().toLowerCase(Locale.ROOT);
    }

    private static ApiException emailTaken() {
        return new ApiException(HttpStatus.CONFLICT, "email_taken", "An account with this email already exists");
    }

    private ApiException invalidSession() {
        return new ApiException(HttpStatus.UNAUTHORIZED, "invalid_session", "Please sign in again");
    }
}
