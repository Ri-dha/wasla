package iq.wasla.stats;

import java.sql.Date;
import java.time.LocalDate;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * FR-07, FR-16: what search and lists read of a creator's stats, kept on {@code creator_profiles}:
 * the verified mark, the numbers of the connected account with the most followers, and whether
 * every account the creator has is disconnected. Only system
 * code may write them (V038), so every method must run inside {@code RlsContext.asSystem}.
 */
@Component
class StatsDerived {

    private static final String FRESH = """
            exists (select 1 from social_accounts a
                    where a.creator_profile_id = p.id and a.status = 'CONNECTED'
                      and (a.last_synced_at at time zone 'Asia/Baghdad')::date >= ?)
            """;

    private static final String TOP = """
            (select a.%s from social_accounts a
             where a.creator_profile_id = p.id and a.status = 'CONNECTED' and a.followers is not null
             order by a.followers desc, a.platform limit 1)
            """;

    private static final String LOST = """
            (exists (select 1 from social_accounts a where a.creator_profile_id = p.id)
             and not exists (select 1 from social_accounts a where a.creator_profile_id = p.id and a.status = 'CONNECTED'))
            """;

    private final JdbcTemplate jdbc;

    StatsDerived(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** After a connect, a sync or a disconnect of one of the creator's accounts. */
    void refresh(UUID profileId, LocalDate today) {
        jdbc.update("update creator_profiles p set verified = " + FRESH + ", top_followers = " + TOP.formatted("followers")
                + ", top_engagement = " + TOP.formatted("engagement_rate") + ", accounts_lost = " + LOST + " where p.id = ?",
                Date.valueOf(StatsRules.freshSince(today)), profileId);
    }

    /** The daily pass: a creator whose last fresh account aged out is no longer verified. Returns how many marks changed. */
    int reconcile(LocalDate today) {
        Date since = Date.valueOf(StatsRules.freshSince(today));
        return jdbc.update("update creator_profiles p set verified = false where p.verified and not " + FRESH, since)
                + jdbc.update("update creator_profiles p set verified = true where not p.verified and " + FRESH, since);
    }
}
