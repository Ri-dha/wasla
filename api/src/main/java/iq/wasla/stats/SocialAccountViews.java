package iq.wasla.stats;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import iq.wasla.profiles.Platform;

/** What the API says of connected accounts. Never a token, nor the platform's own id of an account. */
public final class SocialAccountViews {

    private SocialAccountViews() {
    }

    public record AudienceSliceView(String label, double percent) {
    }

    /**
     * {@code engagementRate}: percent with one decimal. The audience lists are null when the
     * platform does not share them (TikTok). {@code takenAt}: when the numbers were read.
     */
    public record StatsSnapshotView(UUID id, UUID accountId, long followers, long avgViews, long avgLikes,
            long avgComments, double engagementRate, List<AudienceSliceView> audienceByCountry,
            List<AudienceSliceView> audienceByAge, Instant takenAt) {
    }

    /** {@code month} is {@code YYYY-MM} in Baghdad; the followers at that month's last snapshot. */
    public record FollowerPointView(String month, long followers) {
    }

    /**
     * One account with its latest numbers. {@code status}: connected or disconnected.
     * {@code history}: one point per month, oldest first, at most the last 12 months.
     * {@code ageDays}: whole days in Asia/Baghdad since the last sync, null if never synced.
     * {@code stale}: last synced more than 7 days ago.
     */
    public record SocialAccountView(UUID id, UUID creatorId, Platform platform, String handle, String status,
            Instant connectedAt, Instant lastSyncedAt, StatsSnapshotView latest, List<FollowerPointView> history,
            Integer ageDays, boolean stale) {

        public boolean connected() {
            return "connected".equals(status);
        }
    }

    /** A connected account as a list row shows it. */
    public record CardAccountView(Platform platform, String handle, long followers, double engagementRate, long avgViews,
            Instant lastSyncedAt, Integer ageDays, boolean stale) {
    }

    /** {@code simulated}: served by the development-only fake adapter. */
    public record PlatformOptionView(Platform platform, boolean simulated) {
    }

    /** The platforms a creator can connect right now. */
    public record PlatformsView(List<PlatformOptionView> platforms) {
    }

    /** Where to send the creator's browser to sign in at the platform. */
    public record AuthorizeView(String authorizeUrl) {
    }

    public record CallbackRequest(String code, String state) {
    }

    /** A sample account of the fake platform's sign-in page. {@code behaviour}: ok, token_refused or temporary_failure. */
    public record FakeAccountView(String key, String handle, long followers, String behaviour) {
    }

    public record FakeAccountsView(List<FakeAccountView> accounts) {
    }
}
