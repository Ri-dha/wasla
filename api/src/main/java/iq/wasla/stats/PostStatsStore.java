package iq.wasla.stats;

import java.sql.Date;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import iq.wasla.profiles.Platform;
import iq.wasla.stats.PlatformAdapter.PostNumbers;
import iq.wasla.stats.PlatformAdapter.Tokens;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * The rows of {@code post_stats} and what a read of a post needs. Every method must run inside
 * {@code RlsContext.asSystem}: the table accepts writes from system code only, and the account's
 * tokens are read here.
 */
@Component
class PostStatsStore {

    enum Unavailable { NO_ACCOUNT, DISCONNECTED, NOT_FOUND }

    /**
     * An approved post and the creator's account on its platform. {@code accountId} is null when
     * there is none; {@code tokens} is null unless the account is connected.
     */
    record Target(UUID deliverableId, Platform platform, String postUrl, Instant submittedAt, UUID profileId,
            boolean suspended, UUID accountId, boolean connected, String platformAccountId, Tokens tokens,
            boolean hasNumbers) {
    }

    record Due(UUID deliverableId, UUID accountId) {
    }

    private final NamedParameterJdbcTemplate jdbc;
    private final TokenCipher cipher;

    PostStatsStore(NamedParameterJdbcTemplate jdbc, TokenCipher cipher) {
        this.jdbc = jdbc;
        this.cipher = cipher;
    }

    Optional<Target> target(UUID deliverableId) {
        return jdbc.query("""
                select x.platform, x.post_url, x.submitted_at, d.creator_profile_id, u.status as user_status,
                       a.id as account_id, a.status as account_status, a.platform_account_id,
                       t.access_token, t.refresh_token, t.expires_at,
                       exists (select 1 from post_stats s where s.deliverable_id = x.id and s.unavailable is null) as has_numbers
                from deliverables x
                join deals d on d.id = x.deal_id
                join creator_profiles p on p.id = d.creator_profile_id
                join users u on u.id = p.user_id
                left join social_accounts a on a.creator_profile_id = p.id and a.platform = x.platform
                left join social_account_tokens t on t.account_id = a.id
                where x.id = :id and x.state = 'APPROVED'
                """, new MapSqlParameterSource("id", deliverableId), (row, n) -> {
                    boolean connected = "CONNECTED".equals(row.getString("account_status"))
                            && row.getString("access_token") != null;
                    Timestamp expiresAt = row.getTimestamp("expires_at");
                    return new Target(deliverableId, Platform.valueOf(row.getString("platform")), row.getString("post_url"),
                            row.getTimestamp("submitted_at").toInstant(), row.getObject("creator_profile_id", UUID.class),
                            "SUSPENDED".equals(row.getString("user_status")), row.getObject("account_id", UUID.class),
                            connected, row.getString("platform_account_id"),
                            connected ? new Tokens(cipher.decrypt(row.getString("access_token")),
                                    cipher.decrypt(row.getString("refresh_token")),
                                    expiresAt == null ? null : expiresAt.toInstant()) : null,
                            row.getBoolean("has_numbers"));
                }).stream().findFirst();
    }

    /**
     * Approved posts on these platforms still to be read: those whose post went up after
     * {@code cutoff}, and those never read that were approved after it.
     */
    List<Due> due(Collection<Platform> platforms, Instant cutoff) {
        if (platforms.isEmpty()) {
            return List.of();
        }
        return jdbc.query("""
                select x.id, a.id as account_id
                from deliverables x
                join deals d on d.id = x.deal_id
                left join social_accounts a on a.creator_profile_id = d.creator_profile_id and a.platform = x.platform
                left join lateral (select s.posted_at from post_stats s
                                   where s.deliverable_id = x.id and s.unavailable is null
                                   order by s.day desc limit 1) n on true
                where x.state = 'APPROVED' and x.platform in (:platforms)
                  and coalesce(n.posted_at, x.approved_at) > :cutoff
                order by x.approved_at, x.id
                """, new MapSqlParameterSource("platforms", platforms.stream().map(Platform::name).toList())
                        .addValue("cutoff", Timestamp.from(cutoff)),
                (row, n) -> new Due(row.getObject("id", UUID.class), row.getObject("account_id", UUID.class)));
    }

    /** IF-03: the post's numbers of the day, replacing an earlier read of the same day. */
    void recordNumbers(UUID deliverableId, PostNumbers numbers, Instant now, LocalDate today) {
        MapSqlParameterSource params = new MapSqlParameterSource("id", deliverableId).addValue("day", Date.valueOf(today))
                .addValue("views", Math.max(0, numbers.views())).addValue("likes", Math.max(0, numbers.likes()))
                .addValue("comments", Math.max(0, numbers.comments()))
                .addValue("postedAt", Timestamp.from(numbers.postedAt())).addValue("now", Timestamp.from(now));
        jdbc.update("delete from post_stats where deliverable_id = :id and unavailable is not null", params);
        jdbc.update("""
                insert into post_stats (deliverable_id, day, views, likes, comments, posted_at, read_at)
                values (:id, :day, :views, :likes, :comments, :postedAt, :now)
                on conflict (deliverable_id, day) do update
                set views = excluded.views, likes = excluded.likes, comments = excluded.comments,
                    posted_at = excluded.posted_at, read_at = excluded.read_at, updated_at = now()
                """, params);
    }

    /** Why a post never read has no numbers. A post read before keeps its numbers and gets no reason. */
    void recordUnavailable(UUID deliverableId, Unavailable reason, Instant now, LocalDate today) {
        MapSqlParameterSource params = new MapSqlParameterSource("id", deliverableId).addValue("day", Date.valueOf(today))
                .addValue("reason", reason.name()).addValue("now", Timestamp.from(now));
        jdbc.update("delete from post_stats where deliverable_id = :id and unavailable is not null", params);
        jdbc.update("""
                insert into post_stats (deliverable_id, day, unavailable, read_at)
                select :id, :day, :reason, :now
                where not exists (select 1 from post_stats s where s.deliverable_id = :id)
                on conflict (deliverable_id, day) do nothing
                """, params);
    }
}
