package iq.wasla.deals;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import iq.wasla.files.FileView;

/** What the message endpoints answer with. */
public final class MessageViews {

    private MessageViews() {
    }

    /**
     * {@code event} is deal_created, terms_edited, terms_accepted, terms_locked,
     * deliverable_submitted, deliverable_approved, changes_requested, payment_marked_paid,
     * payment_unmarked, payment_not_received, payment_confirmed, payment_auto_confirmed,
     * deal_cancelled or deal_completed. {@code params} are the facts of the line: {@code actor}
     * (the name of the side that did it, where one did), {@code version}, {@code title},
     * {@code amount} and {@code sequence}; for deal_created {@code source} (application or
     * invitation), {@code amount} and, from an application, {@code pitch}.
     */
    public record SystemLineView(String event, Map<String, Object> params) {
    }

    /**
     * {@code kind} is user or system. A system line has an empty {@code body} and its facts in
     * {@code system}; its {@code authorParty} is the side that caused it, or null for the system.
     * {@code attachments} are read at their {@code url} with the access token.
     */
    public record MessageView(UUID id, UUID dealId, MessageKind kind, UUID authorUserId, Party authorParty,
            String authorName, String body, List<FileView> attachments, Instant createdAt, SystemLineView system) {
    }

    /** Oldest first. With {@code hasMore}, ask again with {@code before} set to the first message's id. */
    public record MessagePageView(List<MessageView> messages, boolean hasMore) {
    }

    public record UnreadView(long total) {
    }
}
