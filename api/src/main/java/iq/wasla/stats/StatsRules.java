package iq.wasla.stats;

import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

import iq.wasla.campaigns.CampaignRules;

/** FR-07 and the PRD's 7-day rule, in days of Asia/Baghdad. */
public final class StatsRules {

    public static final int STALE_AFTER_DAYS = 7;

    private StatsRules() {
    }

    /** Whole days from the day of the last sync to today; null for an account never synced. */
    public static Integer ageDays(Instant lastSyncedAt, LocalDate today) {
        return lastSyncedAt == null ? null
                : (int) ChronoUnit.DAYS.between(LocalDate.ofInstant(lastSyncedAt, CampaignRules.BAGHDAD), today);
    }

    /** Stale: last synced more than 7 days ago. */
    public static boolean stale(Instant lastSyncedAt, LocalDate today) {
        Integer age = ageDays(lastSyncedAt, today);
        return age != null && age > STALE_AFTER_DAYS;
    }

    /** An account counts towards Verified while it is connected and its last sync is on or after this day. */
    public static LocalDate freshSince(LocalDate today) {
        return today.minusDays(STALE_AFTER_DAYS);
    }
}
