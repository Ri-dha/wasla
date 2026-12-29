package iq.wasla.stats;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import iq.wasla.campaigns.CampaignRules;
import iq.wasla.common.rls.RlsContext;
import iq.wasla.deals.ApprovedPosts;
import iq.wasla.notifications.NotificationEmails;
import iq.wasla.stats.PlatformAdapter.PostNotFound;
import iq.wasla.stats.PlatformAdapter.PostNumbers;
import iq.wasla.stats.PlatformAdapter.PostRead;
import iq.wasla.stats.PlatformAdapter.PostRef;
import iq.wasla.stats.PlatformAdapter.TemporaryPlatformException;
import iq.wasla.stats.PlatformAdapter.TokenRefusedException;
import iq.wasla.stats.PlatformAdapter.Tokens;
import iq.wasla.stats.PostStatsStore.Due;
import iq.wasla.stats.PostStatsStore.Target;
import iq.wasla.stats.PostStatsStore.Unavailable;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.core.task.TaskExecutor;
import org.springframework.core.task.TaskRejectedException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * THE-39 RP-08, IF-02: reads the views, likes and comments of approved posts from the creator's
 * connected account on the post's platform.
 *
 * <ul>
 *   <li>Once right after the approval, on its own executor, so an approval never waits for a
 *       platform. A read the executor has no room for is left to the daily run.</li>
 *   <li>Daily with the stats sync, while the post went up less than
 *       {@code wasla.stats.post-window-days} ago; a post never read is tried for as long after its
 *       approval.</li>
 *   <li>With no account, a disconnected one, or a post the platform does not find, a post never
 *       read gets the reason; a post read before keeps its last numbers.</li>
 *   <li>A passing failure is tried up to three times, then left for the next run. A refused token
 *       disconnects the account as in the sync.</li>
 * </ul>
 */
@Component
public class PostReads implements ApprovedPosts {

    private static final Logger log = LoggerFactory.getLogger(PostReads.class);
    private static final Duration REFRESH_AHEAD = Duration.ofMinutes(1);

    /** {@code attempts}: every read tried at a platform, retries included. */
    public record Result(int posts, int read, int unavailable, int failed, int disconnected, int attempts) {
    }

    enum Outcome { READ, UNAVAILABLE, KEPT, FAILED, DISCONNECTED, SKIPPED }

    record Attempted(Outcome outcome, int attempts) {
    }

    private final PlatformAdapters adapters;
    private final PostStatsStore store;
    private final SocialAccountStore accounts;
    private final TokenRefusals refusals;
    private final NotificationEmails emails;
    private final StatsProperties properties;
    private final TaskExecutor executor;
    private final TransactionTemplate tx;
    private final Clock clock;
    private final AtomicInteger waiting = new AtomicInteger();

    PostReads(PlatformAdapters adapters, PostStatsStore store, SocialAccountStore accounts, TokenRefusals refusals,
            NotificationEmails emails, StatsProperties properties,
            @Qualifier(StatsConfig.POST_READ_EXECUTOR) TaskExecutor executor, TransactionTemplate tx, Clock clock) {
        this.adapters = adapters;
        this.store = store;
        this.accounts = accounts;
        this.refusals = refusals;
        this.emails = emails;
        this.properties = properties;
        this.executor = executor;
        this.tx = tx;
        this.clock = clock;
    }

    @Override
    public void approved(UUID deliverableId) {
        if (adapters.connectable().isEmpty()) {
            return;
        }
        waiting.incrementAndGet();
        try {
            executor.execute(() -> {
                try {
                    if (read(deliverableId, clock).outcome() == Outcome.DISCONNECTED) {
                        emails.wake();
                    }
                } catch (RuntimeException e) {
                    log.warn("Post {} not read after its approval, the daily run will. reason={}", deliverableId,
                            e.getClass().getSimpleName());
                } finally {
                    waiting.decrementAndGet();
                }
            });
        } catch (TaskRejectedException e) {
            waiting.decrementAndGet();
            log.warn("Post {} waits for the daily run: the read queue is full", deliverableId);
        }
    }

    /** Whether no read started by an approval is queued or under way. */
    public boolean idle() {
        return waiting.get() == 0;
    }

    /**
     * Every post that is due by {@code clock}. After a passing failure the other posts of the same
     * account wait for the next run, as do those of {@code failedAccounts}.
     */
    Result readDue(Clock clock, Set<UUID> failedAccounts) {
        Instant cutoff = clock.instant().minus(Duration.ofDays(properties.postWindowDays()));
        List<Due> due = RlsContext.asSystem(tx, () -> store.due(adapters.connectable(), cutoff));
        Set<UUID> failing = new HashSet<>(failedAccounts);
        int read = 0;
        int unavailable = 0;
        int failed = 0;
        int disconnected = 0;
        int attempts = 0;
        for (Due post : due) {
            if (post.accountId() != null && failing.contains(post.accountId())) {
                failed++;
                continue;
            }
            Attempted attempted;
            try {
                attempted = read(post.deliverableId(), clock);
            } catch (RuntimeException e) {
                log.warn("Post {} not read. reason={}", post.deliverableId(), e.getClass().getSimpleName());
                attempted = new Attempted(Outcome.FAILED, 0);
            }
            attempts += attempted.attempts();
            switch (attempted.outcome()) {
                case READ -> read++;
                case UNAVAILABLE -> unavailable++;
                case DISCONNECTED -> disconnected++;
                case FAILED -> {
                    failed++;
                    if (post.accountId() != null) {
                        failing.add(post.accountId());
                    }
                }
                case KEPT, SKIPPED -> { }
            }
        }
        return new Result(due.size(), read, unavailable, failed, disconnected, attempts);
    }

    Attempted read(UUID deliverableId, Clock clock) {
        Target target = RlsContext.asSystem(tx, () -> store.target(deliverableId)).orElse(null);
        PlatformAdapter adapter = target == null ? null : adapters.find(target.platform()).orElse(null);
        if (adapter == null || target.suspended()) {
            return new Attempted(Outcome.SKIPPED, 0);
        }
        LocalDate today = CampaignRules.today(clock);
        if (!target.connected()) {
            return unavailable(target, target.accountId() == null ? Unavailable.NO_ACCOUNT : Unavailable.DISCONNECTED,
                    clock.instant(), today, 0);
        }
        UUID accountId = target.accountId();
        PostRef post = new PostRef(target.postUrl(), target.submittedAt());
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
                PostRead answer = adapter.fetchPost(tokens, target.platformAccountId(), post);
                Tokens current = refreshed ? tokens : null;
                Instant now = clock.instant();
                if (answer instanceof PostNumbers numbers) {
                    RlsContext.asSystem(tx, () -> {
                        saveTokens(accountId, current);
                        store.recordNumbers(deliverableId, numbers, now, today);
                    });
                    return new Attempted(Outcome.READ, attempt);
                }
                if (answer instanceof PostNotFound) {
                    RlsContext.asSystem(tx, () -> saveTokens(accountId, current));
                    return unavailable(target, Unavailable.NOT_FOUND, now, today, attempt);
                }
            } catch (TokenRefusedException e) {
                Instant now = clock.instant();
                refusals.disconnect(accountId, target.profileId(), now, today);
                unavailable(target, Unavailable.DISCONNECTED, now, today, attempt);
                return new Attempted(Outcome.DISCONNECTED, attempt);
            } catch (TemporaryPlatformException e) {
                if (attempt < StatsProperties.MAX_ATTEMPTS && !pause(properties.waitAfter(attempt))) {
                    break;
                }
            }
        }
        Tokens current = refreshed ? tokens : null;
        RlsContext.asSystem(tx, () -> saveTokens(accountId, current));
        return new Attempted(Outcome.FAILED, tried);
    }

    private Attempted unavailable(Target target, Unavailable reason, Instant now, LocalDate today, int attempts) {
        if (target.hasNumbers()) {
            return new Attempted(Outcome.KEPT, attempts);
        }
        RlsContext.asSystem(tx, () -> store.recordUnavailable(target.deliverableId(), reason, now, today));
        return new Attempted(Outcome.UNAVAILABLE, attempts);
    }

    private void saveTokens(UUID accountId, Tokens refreshed) {
        if (refreshed != null) {
            accounts.saveTokens(accountId, refreshed);
        }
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
