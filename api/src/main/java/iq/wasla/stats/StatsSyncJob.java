package iq.wasla.stats;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import iq.wasla.campaigns.CampaignRules;
import iq.wasla.common.rls.RlsContext;
import iq.wasla.notifications.NotificationEmails;
import iq.wasla.stats.PlatformAdapter.Reading;
import iq.wasla.stats.PlatformAdapter.TemporaryPlatformException;
import iq.wasla.stats.PlatformAdapter.TokenRefusedException;
import iq.wasla.stats.PlatformAdapter.Tokens;
import iq.wasla.stats.SocialAccountStore.SyncTarget;

import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * FR-29, IF-02, FR-07: once a day every connected account is read again and its snapshot of the
 * day written. Each account has its own transaction, so one that fails does not stop the others.
 *
 * <ul>
 *   <li>A read that fails for a passing reason is tried up to three times with growing waits, then
 *       left for the next run with the failure noted on the account.</li>
 *   <li>A token the platform refuses disconnects the account at once; the creator gets a notice
 *       and an email.</li>
 *   <li>Afterwards a creator whose last fresh account has aged past 7 days loses the verified mark.</li>
 *   <li>Last, the approved posts still inside their window are read ({@link PostReads}).</li>
 * </ul>
 */
@Component
public class StatsSyncJob {

    private static final Logger log = LoggerFactory.getLogger(StatsSyncJob.class);
    private static final Duration REFRESH_AHEAD = Duration.ofMinutes(1);

    /** {@code attempts}: every read tried at a platform, retries included. */
    public record Result(int accounts, int synced, int failed, int disconnected, int attempts) {
    }

    private enum Outcome { SYNCED, FAILED, DISCONNECTED, SKIPPED }

    private record Attempted(Outcome outcome, int attempts) {
    }

    private final PlatformAdapters adapters;
    private final SocialAccountStore store;
    private final StatsDerived derived;
    private final TokenRefusals refusals;
    private final PostReads posts;
    private final NotificationEmails emails;
    private final StatsProperties properties;
    private final TransactionTemplate tx;
    private final Clock clock;

    StatsSyncJob(PlatformAdapters adapters, SocialAccountStore store, StatsDerived derived, TokenRefusals refusals,
            PostReads posts, NotificationEmails emails, StatsProperties properties, TransactionTemplate tx, Clock clock) {
        this.adapters = adapters;
        this.store = store;
        this.derived = derived;
        this.refusals = refusals;
        this.posts = posts;
        this.emails = emails;
        this.properties = properties;
        this.tx = tx;
        this.clock = clock;
    }

    @Scheduled(cron = "${wasla.jobs.stats-sync.cron:0 30 3 * * *}", zone = "Asia/Baghdad")
    @SchedulerLock(name = "stats-sync", lockAtMostFor = "PT2H", lockAtLeastFor = "PT30S")
    public void run() {
        sync(clock);
    }

    /** Everything above by {@code clock}, then the posts that are due ({@link PostReads}); no lock. */
    public Result sync(Clock clock) {
        List<UUID> ids = RlsContext.asSystem(tx, store::accountsToSync);
        Set<UUID> failedAccounts = new HashSet<>();
        int synced = 0;
        int failed = 0;
        int disconnected = 0;
        int attempts = 0;
        for (UUID id : ids) {
            Attempted attempted;
            try {
                attempted = syncOne(id, clock);
            } catch (RuntimeException e) {
                log.warn("Stats sync failed for account {}. reason={}", id, e.getClass().getSimpleName());
                attempted = new Attempted(Outcome.FAILED, 0);
            }
            attempts += attempted.attempts();
            switch (attempted.outcome()) {
                case SYNCED -> synced++;
                case FAILED -> {
                    failed++;
                    failedAccounts.add(id);
                }
                case DISCONNECTED -> disconnected++;
                case SKIPPED -> { }
            }
        }
        LocalDate today = CampaignRules.today(clock);
        Instant now = clock.instant();
        RlsContext.asSystem(tx, () -> {
            derived.reconcile(today);
            store.deleteStatesExpiredBefore(now.minus(Duration.ofDays(1)));
        });
        Result result = new Result(ids.size(), synced, failed, disconnected, attempts);
        log.info("Stats sync: {} account(s), {} synced, {} failed, {} disconnected, {} read(s)", result.accounts(),
                result.synced(), result.failed(), result.disconnected(), result.attempts());
        try {
            PostReads.Result read = posts.readDue(clock, failedAccounts);
            log.info("Post numbers: {} post(s) due, {} read, {} not available, {} failed, {} account(s) disconnected, {} read(s)",
                    read.posts(), read.read(), read.unavailable(), read.failed(), read.disconnected(), read.attempts());
            disconnected += read.disconnected();
        } catch (RuntimeException e) {
            log.warn("Post numbers not read in this run. reason={}", e.getClass().getSimpleName());
        }
        if (disconnected > 0) {
            emails.wake();
        }
        return result;
    }

    private Attempted syncOne(UUID accountId, Clock clock) {
        SyncTarget target = RlsContext.asSystem(tx, () -> store.syncTarget(accountId)).orElse(null);
        PlatformAdapter adapter = target == null ? null : adapters.find(target.account().platform()).orElse(null);
        if (adapter == null) {
            return new Attempted(Outcome.SKIPPED, 0);
        }
        UUID profileId = target.account().profileId();
        LocalDate today = CampaignRules.today(clock);
        Tokens tokens = target.tokens();
        boolean refreshed = false;
        int tried = 0;
        for (int attempt = 1; attempt <= StatsProperties.MAX_ATTEMPTS; attempt++) {
            tried = attempt;
            try {
                if (tokens.refreshToken() != null && tokens.expiresAt() != null
                        && !tokens.expiresAt().isAfter(clock.instant().plus(REFRESH_AHEAD))) {
                    tokens = adapter.refresh(tokens);
                    refreshed = true;
                }
                Reading reading = adapter.fetch(tokens, target.account().platformAccountId());
                Tokens current = refreshed ? tokens : null;
                Instant now = clock.instant();
                RlsContext.asSystem(tx, () -> {
                    if (current != null) {
                        store.saveTokens(accountId, current);
                    }
                    store.recordSnapshot(accountId, reading, now, today);
                    derived.refresh(profileId, today);
                });
                return new Attempted(Outcome.SYNCED, attempt);
            } catch (TokenRefusedException e) {
                refusals.disconnect(accountId, profileId, clock.instant(), today);
                return new Attempted(Outcome.DISCONNECTED, attempt);
            } catch (TemporaryPlatformException e) {
                if (attempt < StatsProperties.MAX_ATTEMPTS && !pause(properties.waitAfter(attempt))) {
                    break;
                }
            }
        }
        Tokens current = refreshed ? tokens : null;
        Instant now = clock.instant();
        RlsContext.asSystem(tx, () -> {
            if (current != null) {
                store.saveTokens(accountId, current);
            }
            store.recordFailure(accountId, now);
        });
        return new Attempted(Outcome.FAILED, tried);
    }

    private static boolean pause(Duration wait) {
        try {
            Thread.sleep(wait);
            return true;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
    }
}
