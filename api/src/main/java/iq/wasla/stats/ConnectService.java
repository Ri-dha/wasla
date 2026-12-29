package iq.wasla.stats;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;

import iq.wasla.campaigns.CampaignRules;
import iq.wasla.common.audit.AuditLogService;
import iq.wasla.common.ratelimit.RateLimiter;
import iq.wasla.common.rls.RlsContext;
import iq.wasla.common.security.CurrentUser;
import iq.wasla.common.security.WaslaSecurityProperties;
import iq.wasla.common.web.ApiException;
import iq.wasla.profiles.Platform;
import iq.wasla.stats.PlatformAdapter.Connection;
import iq.wasla.stats.PlatformAdapter.Reading;
import iq.wasla.stats.PlatformAdapter.TemporaryPlatformException;
import iq.wasla.stats.PlatformAdapter.TokenRefusedException;
import iq.wasla.stats.SocialAccountStore.Account;
import iq.wasla.stats.SocialAccountStore.State;
import iq.wasla.stats.SocialAccountViews.AuthorizeView;
import iq.wasla.stats.SocialAccountViews.CallbackRequest;
import iq.wasla.stats.SocialAccountViews.SocialAccountView;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * FR-28: a creator connects, reconnects and disconnects a platform account through the platform's
 * own sign-in.
 *
 * <p>Starting answers with the platform's address and keeps the hash of a random state, bound to
 * the creator and the platform for ten minutes. The platform sends the browser back to a page of
 * the website, which is signed in and hands the code and the state to {@link #complete}. The state
 * is used up before the code is exchanged, so neither works twice. One account per platform for a
 * creator, and a platform account belongs to one creator.
 */
@Service
class ConnectService {

    static final String CALLBACK_PATH = "/social/callback/";
    private static final int STARTS_PER_HOUR = 30;

    private final PlatformAdapters adapters;
    private final SocialAccountStore store;
    private final SocialAccounts accounts;
    private final StatsDerived derived;
    private final AuditLogService audit;
    private final RateLimiter rateLimiter;
    private final StatsProperties properties;
    private final String webBaseUrl;
    private final TransactionTemplate tx;
    private final Clock clock;
    private final SecureRandom random = new SecureRandom();

    ConnectService(PlatformAdapters adapters, SocialAccountStore store, SocialAccounts accounts, StatsDerived derived,
            AuditLogService audit, RateLimiter rateLimiter, StatsProperties properties, WaslaSecurityProperties security,
            TransactionTemplate tx, Clock clock) {
        this.adapters = adapters;
        this.store = store;
        this.accounts = accounts;
        this.derived = derived;
        this.audit = audit;
        this.rateLimiter = rateLimiter;
        this.properties = properties;
        this.webBaseUrl = security.webBaseUrl();
        this.tx = tx;
        this.clock = clock;
    }

    List<SocialAccountView> mine() {
        UUID userId = CurrentUser.id();
        UUID profileId = profileOf(userId);
        return tx.execute(s -> accounts.ofCreator(profileId, false));
    }

    AuthorizeView start(Platform platform) {
        UUID userId = CurrentUser.id();
        PlatformAdapter adapter = adapter(platform);
        UUID profileId = profileOf(userId);
        if (RlsContext.asSystem(tx, () -> store.existsFor(profileId, platform))) {
            throw alreadyConnected();
        }
        return authorize(adapter, userId, null);
    }

    /** The same sign-in for an account that is stale or disconnected; it must come back as the same platform account. */
    AuthorizeView startReconnect(UUID accountId) {
        UUID userId = CurrentUser.id();
        UUID profileId = profileOf(userId);
        Account account = RlsContext.asSystem(tx, () -> store.findOwned(accountId, profileId))
                .orElseThrow(ConnectService::notFound);
        return authorize(adapter(account.platform()), userId, account.id());
    }

    SocialAccountView complete(Platform platform, CallbackRequest request) {
        UUID userId = CurrentUser.id();
        if (request == null || blank(request.code()) || blank(request.state())) {
            throw invalidState();
        }
        PlatformAdapter adapter = adapter(platform);
        Instant now = clock.instant();
        LocalDate today = CampaignRules.today(clock);
        State state = RlsContext.asSystem(tx, () -> store.consumeState(hash(request.state()), userId, platform, now))
                .orElseThrow(ConnectService::invalidState);

        Connection connection;
        Reading first;
        try {
            connection = adapter.exchange(request.code(), redirectUri(platform));
            first = firstReading(adapter, connection);
        } catch (TokenRefusedException e) {
            throw invalidState();
        } catch (TemporaryPlatformException e) {
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "platform_unavailable",
                    "The platform did not answer; try again in a moment");
        }

        UUID accountId;
        try {
            accountId = RlsContext.asSystem(tx, () -> store(userId, platform, state, connection, first, now, today));
        } catch (DataIntegrityViolationException e) {
            // Two sign-ins finishing at once: the second meets one of the two unique keys.
            String message = String.valueOf(e.getMostSpecificCause().getMessage());
            throw message.contains("social_accounts_platform_account_key") ? accountTaken() : alreadyConnected();
        }
        return tx.execute(s -> accounts.one(accountId));
    }

    /** Removes the account with its tokens and snapshots. */
    void disconnect(UUID accountId) {
        UUID userId = CurrentUser.id();
        LocalDate today = CampaignRules.today(clock);
        RlsContext.asSystem(tx, () -> {
            UUID profileId = store.profileIdOf(userId).orElseThrow(ConnectService::notFound);
            Account account = store.findOwned(accountId, profileId).orElseThrow(ConnectService::notFound);
            store.delete(account.id());
            audit.record("social_account", account.id(), "disconnected", account.status(), null);
            derived.refresh(profileId, today);
        });
    }

    // The account is connected even when the first read fails for a passing reason; the sync reads it later.
    private static Reading firstReading(PlatformAdapter adapter, Connection connection) {
        try {
            return adapter.fetch(connection.tokens(), connection.platformAccountId());
        } catch (TemporaryPlatformException e) {
            return null;
        }
    }

    private UUID store(UUID userId, Platform platform, State state, Connection connection, Reading first, Instant now,
            LocalDate today) {
        UUID profileId = store.profileIdOf(userId).orElseThrow(ConnectService::notFound);
        UUID accountId;
        if (state.accountId() == null) {
            if (store.existsFor(profileId, platform)) {
                throw alreadyConnected();
            }
            if (store.taken(platform, connection.platformAccountId())) {
                throw accountTaken();
            }
            accountId = store.insertAccount(profileId, platform, connection, now);
            audit.record("social_account", accountId, "connected", null, "CONNECTED");
        } else {
            Account account = store.findOwned(state.accountId(), profileId).orElseThrow(ConnectService::invalidState);
            if (!account.platformAccountId().equals(connection.platformAccountId())) {
                throw new ApiException(HttpStatus.CONFLICT, "account_mismatch",
                        "Sign in with the same platform account that was connected before");
            }
            accountId = account.id();
            store.reconnect(accountId, connection);
            audit.record("social_account", accountId, "reconnected", account.status(), "CONNECTED");
        }
        store.saveTokens(accountId, connection.tokens());
        if (first == null) {
            store.recordFailure(accountId, now);
        } else {
            store.recordSnapshot(accountId, first, now, today);
        }
        derived.refresh(profileId, today);
        return accountId;
    }

    private AuthorizeView authorize(PlatformAdapter adapter, UUID userId, UUID accountId) {
        rateLimiter.check("social-connect:" + userId, STARTS_PER_HOUR, Duration.ofHours(1));
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        String state = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        Instant expiresAt = clock.instant().plus(properties.stateTtl());
        RlsContext.asSystem(tx, () -> store.createState(hash(state), userId, adapter.platform(), accountId, expiresAt));
        return new AuthorizeView(adapter.authorizeUrl(state, redirectUri(adapter.platform())));
    }

    private PlatformAdapter adapter(Platform platform) {
        return adapters.find(platform).orElseThrow(() -> new ApiException(HttpStatus.CONFLICT, "platform_unavailable",
                "This platform cannot be connected yet"));
    }

    private UUID profileOf(UUID userId) {
        return RlsContext.asSystem(tx, () -> store.profileIdOf(userId)).orElseThrow(ConnectService::notFound);
    }

    /** The page of the website the platform sends the browser back to; the website adds the language. */
    private String redirectUri(Platform platform) {
        return webBaseUrl + CALLBACK_PATH + platform.json();
    }

    static String hash(String state) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(state.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static boolean blank(String value) {
        return value == null || value.isBlank();
    }

    static ApiException notFound() {
        return new ApiException(HttpStatus.NOT_FOUND, "social_account_not_found", "Connected account not found");
    }

    private static ApiException invalidState() {
        return new ApiException(HttpStatus.CONFLICT, "invalid_state",
                "This sign-in is no longer valid; start connecting again");
    }

    private static ApiException alreadyConnected() {
        return new ApiException(HttpStatus.CONFLICT, "already_connected", "You already have an account on this platform");
    }

    private static ApiException accountTaken() {
        return new ApiException(HttpStatus.CONFLICT, "account_taken",
                "This platform account is connected to another Wasla creator");
    }
}
