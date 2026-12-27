package iq.wasla.notifications;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** What the notification endpoints answer with. */
public final class NotificationViews {

    private NotificationViews() {
    }

    /**
     * Where a notice leads. {@code type} is deal (with {@code id} and {@code tab}: terms, work or
     * messages), applicants or campaign (with the campaign's {@code id}), applications, payments,
     * profile, admin_users or admin_deal (with the deal's {@code id}).
     */
    public record TargetView(String type, String id, String tab) {
    }

    /**
     * {@code kind} is one of {@link NotificationKind}, in lower case; {@code topic} is
     * applications, terms, deliverables, payments, messages or account. {@code createdAt} is when
     * what the notice tells of last happened. {@code actorName} is who did it, or for a payment
     * reminder the other side. {@code detail} depends on the kind: a terms version, a
     * deliverable's title, the newest message's first 140 characters, a reviewer's note, a due
     * date, the day a marked payment confirms itself, the outcome of a settled dispute
     * (return_to_active, complete or cancel) or the note of the admin who closed a campaign.
     * {@code count} is the unread messages of a thread's notice.
     */
    public record NotificationView(UUID id, UUID userId, String kind, String topic, Instant createdAt, Instant readAt,
            String actorName, UUID campaignId, String campaignTitle, UUID dealId, UUID applicationId, UUID paymentId,
            UUID deliverableId, Long amount, Integer count, String detail, TargetView target) {
    }

    /** Newest first; {@code unread} counts every unread notice, not only this page's. */
    public record NotificationPage(List<NotificationView> items, int page, int pageSize, long total, int pageCount,
            long unread) {
    }

    public record UnreadCountView(long count) {
    }

    /** Whether each topic's notices also go to the user's email. */
    public record PrefsView(boolean applications, boolean terms, boolean deliverables, boolean payments, boolean messages) {
    }

    /** A topic left out keeps its setting. */
    public record PrefsRequest(Boolean applications, Boolean terms, Boolean deliverables, Boolean payments, Boolean messages) {
    }
}
