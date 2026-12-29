package iq.wasla.stats;

import java.sql.Date;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import iq.wasla.campaigns.CampaignRules;
import iq.wasla.profiles.Platform;
import iq.wasla.stats.SocialAccountViews.AudienceSliceView;
import iq.wasla.stats.SocialAccountViews.CardAccountView;
import iq.wasla.stats.SocialAccountViews.FollowerPointView;
import iq.wasla.stats.SocialAccountViews.SocialAccountView;
import iq.wasla.stats.SocialAccountViews.StatsSnapshotView;

import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;

import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * FR-06: connected accounts with their latest numbers, for the pages that show a creator. Every
 * method reads inside the caller's transaction, so row-level security decides what is seen: an
 * account is readable exactly when its creator's profile is.
 */
@Service
public class SocialAccounts {

    static final int HISTORY_MONTHS = 12;

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final TypeReference<List<AudienceSliceView>> SLICES = new TypeReference<>() {
    };

    private static final String ACCOUNTS = """
            select a.id, a.creator_profile_id, a.platform, a.handle, a.status, a.connected_at, a.last_synced_at,
                   s.id as snapshot_id, s.followers, s.avg_views, s.avg_likes, s.avg_comments, s.engagement_rate,
                   s.audience_by_country::text as by_country, s.audience_by_age::text as by_age, s.taken_at
            from social_accounts a
            left join lateral (select * from stats_snapshots x where x.account_id = a.id order by x.day desc limit 1) s on true
            where %s
            order by a.platform
            """;

    private final NamedParameterJdbcTemplate jdbc;
    private final Clock clock;

    SocialAccounts(NamedParameterJdbcTemplate jdbc, Clock clock) {
        this.jdbc = jdbc;
        this.clock = clock;
    }

    /** Each creator's accounts in platform order. {@code connectedOnly} leaves out the disconnected ones, as everyone but the owner sees them. */
    public Map<UUID, List<SocialAccountView>> ofCreators(Collection<UUID> profileIds, boolean connectedOnly) {
        if (profileIds.isEmpty()) {
            return Map.of();
        }
        List<SocialAccountView> found = load("a.creator_profile_id in (:ids)" + (connectedOnly ? " and a.status = 'CONNECTED'" : ""),
                Map.of("ids", profileIds));
        Map<UUID, List<SocialAccountView>> byCreator = new HashMap<>();
        found.forEach(account -> byCreator.computeIfAbsent(account.creatorId(), id -> new ArrayList<>()).add(account));
        return byCreator;
    }

    public List<SocialAccountView> ofCreator(UUID profileId, boolean connectedOnly) {
        return ofCreators(List.of(profileId), connectedOnly).getOrDefault(profileId, List.of());
    }

    SocialAccountView one(UUID accountId) {
        return load("a.id = :id", Map.of("id", accountId)).stream().findFirst().orElse(null);
    }

    /** Each creator's connected accounts that have numbers, the one with the most followers first. */
    public Map<UUID, List<CardAccountView>> cardAccounts(Collection<UUID> profileIds) {
        if (profileIds.isEmpty()) {
            return Map.of();
        }
        LocalDate today = CampaignRules.today(clock);
        Map<UUID, List<CardAccountView>> byCreator = new HashMap<>();
        jdbc.query("""
                select a.creator_profile_id, a.platform, a.handle, a.followers, a.engagement_rate, a.avg_views, a.last_synced_at
                from social_accounts a
                where a.creator_profile_id in (:ids) and a.status = 'CONNECTED' and a.followers is not null
                order by a.followers desc, a.platform
                """, Map.of("ids", profileIds), row -> {
                    Instant syncedAt = instant(row, "last_synced_at");
                    byCreator.computeIfAbsent(row.getObject("creator_profile_id", UUID.class), id -> new ArrayList<>())
                            .add(new CardAccountView(platform(row), row.getString("handle"), row.getLong("followers"),
                                    row.getBigDecimal("engagement_rate").doubleValue(), row.getLong("avg_views"), syncedAt,
                                    StatsRules.ageDays(syncedAt, today), StatsRules.stale(syncedAt, today)));
                });
        return byCreator;
    }

    /**
     * The followers of each connected account of a creator at the last snapshot of each month
     * from {@code from} to {@code to}, oldest first; months without a snapshot are left out.
     */
    public Map<Platform, List<FollowerPointView>> followersByMonth(UUID profileId, LocalDate from, LocalDate to) {
        Map<Platform, List<FollowerPointView>> byPlatform = new java.util.EnumMap<>(Platform.class);
        jdbc.query("""
                select distinct on (a.platform, to_char(s.day, 'YYYY-MM')) a.platform, to_char(s.day, 'YYYY-MM') as month, s.followers
                from social_accounts a join stats_snapshots s on s.account_id = a.id
                where a.creator_profile_id = :creator and a.status = 'CONNECTED' and s.day between :from and :to
                order by a.platform, to_char(s.day, 'YYYY-MM'), s.day desc
                """, Map.of("creator", profileId, "from", Date.valueOf(from), "to", Date.valueOf(to)), row -> {
                    byPlatform.computeIfAbsent(platform(row), platform -> new ArrayList<>())
                            .add(new FollowerPointView(row.getString("month"), row.getLong("followers")));
                });
        return byPlatform;
    }

    private List<SocialAccountView> load(String where, Map<String, ?> params) {
        LocalDate today = CampaignRules.today(clock);
        record Loaded(UUID id, UUID creatorId, Platform platform, String handle, String status, Instant connectedAt,
                Instant lastSyncedAt, StatsSnapshotView latest) {
        }
        List<Loaded> loaded = jdbc.query(ACCOUNTS.formatted(where), params, (row, n) -> {
            UUID id = row.getObject("id", UUID.class);
            UUID snapshotId = row.getObject("snapshot_id", UUID.class);
            StatsSnapshotView latest = snapshotId == null ? null
                    : new StatsSnapshotView(snapshotId, id, row.getLong("followers"), row.getLong("avg_views"),
                            row.getLong("avg_likes"), row.getLong("avg_comments"),
                            row.getBigDecimal("engagement_rate").doubleValue(), slices(row.getString("by_country")),
                            slices(row.getString("by_age")), instant(row, "taken_at"));
            return new Loaded(id, row.getObject("creator_profile_id", UUID.class), platform(row), row.getString("handle"),
                    row.getString("status").toLowerCase(Locale.ROOT), instant(row, "connected_at"),
                    instant(row, "last_synced_at"), latest);
        });
        if (loaded.isEmpty()) {
            return List.of();
        }
        Map<UUID, List<FollowerPointView>> history = new HashMap<>();
        jdbc.query("""
                select distinct on (s.account_id, to_char(s.day, 'YYYY-MM')) s.account_id, to_char(s.day, 'YYYY-MM') as month, s.followers
                from stats_snapshots s
                where s.account_id in (:ids) and s.day >= :from
                order by s.account_id, to_char(s.day, 'YYYY-MM'), s.day desc
                """, Map.of("ids", loaded.stream().map(Loaded::id).toList(),
                        "from", Date.valueOf(today.withDayOfMonth(1).minusMonths(HISTORY_MONTHS - 1L))), row -> {
                    history.computeIfAbsent(row.getObject("account_id", UUID.class), id -> new ArrayList<>())
                            .add(new FollowerPointView(row.getString("month"), row.getLong("followers")));
                });
        return loaded.stream().map(account -> new SocialAccountView(account.id(), account.creatorId(), account.platform(),
                account.handle(), account.status(), account.connectedAt(), account.lastSyncedAt(), account.latest(),
                history.getOrDefault(account.id(), List.of()), StatsRules.ageDays(account.lastSyncedAt(), today),
                StatsRules.stale(account.lastSyncedAt(), today))).toList();
    }

    static String json(List<PlatformAdapter.AudienceShare> shares) {
        return shares == null ? null
                : JSON.writeValueAsString(shares.stream().map(share -> new AudienceSliceView(share.label(), share.percent())).toList());
    }

    private static List<AudienceSliceView> slices(String json) {
        return json == null ? null : JSON.readValue(json, SLICES);
    }

    private static Platform platform(ResultSet row) throws SQLException {
        return Platform.valueOf(row.getString("platform"));
    }

    private static Instant instant(ResultSet row, String column) throws SQLException {
        Timestamp value = row.getTimestamp(column);
        return value == null ? null : value.toInstant();
    }
}
