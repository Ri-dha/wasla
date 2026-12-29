package iq.wasla.stats;

import java.sql.Date;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import iq.wasla.profiles.Platform;
import iq.wasla.stats.PlatformAdapter.Connection;
import iq.wasla.stats.PlatformAdapter.Reading;
import iq.wasla.stats.PlatformAdapter.Tokens;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * The rows of accounts, tokens, snapshots and sign-in states. Tokens are encrypted here on the
 * way in and decrypted on the way out, and nothing else reads that table. Every method must run
 * inside {@code RlsContext.asSystem}: the tables accept these writes from system code only.
 */
@Component
class SocialAccountStore {

    record Account(UUID id, UUID profileId, Platform platform, String platformAccountId, String status) {
    }

    /** An account to sync, with its tokens in the clear. */
    record SyncTarget(Account account, Tokens tokens) {
    }

    /** {@code accountId}: the account being reconnected, or null for a new connection. */
    record State(UUID accountId) {
    }

    private final JdbcTemplate jdbc;
    private final TokenCipher cipher;

    SocialAccountStore(JdbcTemplate jdbc, TokenCipher cipher) {
        this.jdbc = jdbc;
        this.cipher = cipher;
    }

    Optional<UUID> profileIdOf(UUID userId) {
        return jdbc.queryForList("select id from creator_profiles where user_id = ? and not deleted", UUID.class, userId)
                .stream().findFirst();
    }

    boolean existsFor(UUID profileId, Platform platform) {
        return Boolean.TRUE.equals(jdbc.queryForObject(
                "select exists (select 1 from social_accounts where creator_profile_id = ? and platform = ?)",
                Boolean.class, profileId, platform.name()));
    }

    boolean taken(Platform platform, String platformAccountId) {
        return Boolean.TRUE.equals(jdbc.queryForObject(
                "select exists (select 1 from social_accounts where platform = ? and platform_account_id = ?)",
                Boolean.class, platform.name(), platformAccountId));
    }

    /** The creator's own account, locked until the transaction ends. */
    Optional<Account> findOwned(UUID accountId, UUID profileId) {
        return jdbc.query("""
                select id, creator_profile_id, platform, platform_account_id, status
                from social_accounts where id = ? and creator_profile_id = ? for update
                """, (row, n) -> new Account(row.getObject(1, UUID.class), row.getObject(2, UUID.class),
                        Platform.valueOf(row.getString(3)), row.getString(4), row.getString(5)), accountId, profileId)
                .stream().findFirst();
    }

    void createState(String stateHash, UUID userId, Platform platform, UUID accountId, Instant expiresAt) {
        jdbc.update("insert into social_connect_states (state_hash, user_id, platform, account_id, expires_at) values (?, ?, ?, ?, ?)",
                stateHash, userId, platform.name(), accountId, Timestamp.from(expiresAt));
    }

    /** Uses the state up if it is this user's, for this platform, unused and not expired. */
    Optional<State> consumeState(String stateHash, UUID userId, Platform platform, Instant now) {
        List<State> used = jdbc.query("""
                update social_connect_states set used_at = ?, updated_at = now()
                where state_hash = ? and user_id = ? and platform = ? and used_at is null and expires_at > ?
                returning account_id
                """, (row, n) -> new State(row.getObject(1, UUID.class)),
                Timestamp.from(now), stateHash, userId, platform.name(), Timestamp.from(now));
        return used.stream().findFirst();
    }

    int deleteStatesExpiredBefore(Instant moment) {
        return jdbc.update("delete from social_connect_states where expires_at < ?", Timestamp.from(moment));
    }

    UUID insertAccount(UUID profileId, Platform platform, Connection connection, Instant now) {
        return jdbc.queryForObject("""
                insert into social_accounts (creator_profile_id, platform, platform_account_id, handle, status, connected_at)
                values (?, ?, ?, ?, 'CONNECTED', ?) returning id
                """, UUID.class, profileId, platform.name(), connection.platformAccountId(), handle(connection),
                Timestamp.from(now));
    }

    void reconnect(UUID accountId, Connection connection) {
        jdbc.update("update social_accounts set status = 'CONNECTED', handle = ?, last_failure = null, last_failure_at = null,"
                + " updated_at = now() where id = ?", handle(connection), accountId);
    }

    void saveTokens(UUID accountId, Tokens tokens) {
        jdbc.update("""
                insert into social_account_tokens (account_id, access_token, refresh_token, expires_at)
                values (?, ?, ?, ?)
                on conflict (account_id) do update
                set access_token = excluded.access_token, refresh_token = excluded.refresh_token,
                    expires_at = excluded.expires_at, updated_at = now()
                """, accountId, cipher.encrypt(tokens.accessToken()), cipher.encrypt(tokens.refreshToken()),
                tokens.expiresAt() == null ? null : Timestamp.from(tokens.expiresAt()));
    }

    /** Connected accounts whose creator's account is active; a suspended or deleted creator's are left alone. */
    List<UUID> accountsToSync() {
        return jdbc.queryForList("""
                select a.id from social_accounts a
                join creator_profiles p on p.id = a.creator_profile_id
                join users u on u.id = p.user_id
                where a.status = 'CONNECTED' and u.status = 'ACTIVE' and not p.deleted
                order by a.last_synced_at nulls first, a.id
                """, UUID.class);
    }

    Optional<SyncTarget> syncTarget(UUID accountId) {
        return jdbc.query("""
                select a.id, a.creator_profile_id, a.platform, a.platform_account_id, a.status,
                       t.access_token, t.refresh_token, t.expires_at
                from social_accounts a join social_account_tokens t on t.account_id = a.id
                where a.id = ? and a.status = 'CONNECTED'
                """, (row, n) -> {
                    Timestamp expiresAt = row.getTimestamp(8);
                    return new SyncTarget(
                            new Account(row.getObject(1, UUID.class), row.getObject(2, UUID.class),
                                    Platform.valueOf(row.getString(3)), row.getString(4), row.getString(5)),
                            new Tokens(cipher.decrypt(row.getString(6)), cipher.decrypt(row.getString(7)),
                                    expiresAt == null ? null : expiresAt.toInstant()));
                }, accountId).stream().findFirst();
    }

    /**
     * FR-29, IF-03: today's snapshot of the account, replacing an earlier one of the same day, and
     * its numbers on the account row. False when the account is gone or no longer connected.
     */
    boolean recordSnapshot(UUID accountId, Reading reading, Instant now, LocalDate today) {
        if (jdbc.queryForList("select id from social_accounts where id = ? and status = 'CONNECTED' for update",
                UUID.class, accountId).isEmpty()) {
            return false;
        }
        SnapshotNumbers numbers = SnapshotNumbers.of(reading);
        jdbc.update("""
                insert into stats_snapshots (account_id, day, followers, posts_counted, avg_views, avg_likes, avg_comments,
                    engagement_rate, audience_by_country, audience_by_age, taken_at)
                values (?, ?, ?, ?, ?, ?, ?, ?, ?::jsonb, ?::jsonb, ?)
                on conflict (account_id, day) do update
                set followers = excluded.followers, posts_counted = excluded.posts_counted, avg_views = excluded.avg_views,
                    avg_likes = excluded.avg_likes, avg_comments = excluded.avg_comments,
                    engagement_rate = excluded.engagement_rate, audience_by_country = excluded.audience_by_country,
                    audience_by_age = excluded.audience_by_age, taken_at = excluded.taken_at, updated_at = now()
                """, accountId, Date.valueOf(today), numbers.followers(), numbers.postsCounted(), numbers.avgViews(),
                numbers.avgLikes(), numbers.avgComments(), numbers.engagementRate(),
                SocialAccounts.json(reading.audienceByCountry()), SocialAccounts.json(reading.audienceByAge()),
                Timestamp.from(now));
        jdbc.update("""
                update social_accounts
                set followers = ?, avg_views = ?, engagement_rate = ?, last_synced_at = ?, last_failure = null,
                    last_failure_at = null, updated_at = now()
                where id = ?
                """, numbers.followers(), numbers.avgViews(), numbers.engagementRate(), Timestamp.from(now), accountId);
        return true;
    }

    void recordFailure(UUID accountId, Instant now) {
        jdbc.update("update social_accounts set last_failure = 'TEMPORARY', last_failure_at = ?, updated_at = now() where id = ?",
                Timestamp.from(now), accountId);
    }

    /** FR-29: the platform refused the token. The tokens are of no more use and go; the creator is told. */
    boolean markDisconnected(UUID accountId, Instant now) {
        int changed = jdbc.update("""
                update social_accounts
                set status = 'DISCONNECTED', last_failure = 'TOKEN_REFUSED', last_failure_at = ?, updated_at = now()
                where id = ? and status = 'CONNECTED'
                """, Timestamp.from(now), accountId);
        if (changed == 0) {
            return false;
        }
        jdbc.update("delete from social_account_tokens where account_id = ?", accountId);
        jdbc.queryForObject("select count(*) from (select app.social_account_disconnected(?)) told", Integer.class, accountId);
        return true;
    }

    /** The tokens and snapshots go with the row. */
    void delete(UUID accountId) {
        jdbc.update("delete from social_accounts where id = ?", accountId);
    }

    private static String handle(Connection connection) {
        String handle = connection.handle() == null || connection.handle().isBlank() ? connection.platformAccountId()
                : connection.handle().strip();
        return handle.length() > 120 ? handle.substring(0, 120) : handle;
    }
}
