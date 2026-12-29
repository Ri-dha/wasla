package iq.wasla.notifications;

import static iq.wasla.notifications.NotificationKind.Target.ADMIN_USERS;
import static iq.wasla.notifications.NotificationKind.Target.APPLICANTS;
import static iq.wasla.notifications.NotificationKind.Target.APPLICATIONS;
import static iq.wasla.notifications.NotificationKind.Target.CAMPAIGN;
import static iq.wasla.notifications.NotificationKind.Target.DEAL_MESSAGES;
import static iq.wasla.notifications.NotificationKind.Target.DEAL_TERMS;
import static iq.wasla.notifications.NotificationKind.Target.DEAL_WORK;
import static iq.wasla.notifications.NotificationKind.Target.PAYMENTS;
import static iq.wasla.notifications.NotificationKind.Target.PROFILE;

import java.util.Arrays;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Every kind the triggers of V029, the reminders of V031 and the functions of V033 and V038 write,
 * with its topic and where it leads. A notice written for an admin about a deal (V033) is of the account
 * topic and opens the admin's deals page instead: see {@link NotificationFacts#forAdmin}.
 */
public enum NotificationKind {
    APPLICATION_RECEIVED(NotificationTopic.APPLICATIONS, APPLICANTS),
    APPLICATION_SHORTLISTED(NotificationTopic.APPLICATIONS, APPLICATIONS),
    APPLICATION_ACCEPTED(NotificationTopic.APPLICATIONS, DEAL_TERMS),
    APPLICATION_REJECTED(NotificationTopic.APPLICATIONS, APPLICATIONS),
    INVITATION_RECEIVED(NotificationTopic.APPLICATIONS, APPLICATIONS),
    INVITATION_ACCEPTED(NotificationTopic.APPLICATIONS, DEAL_TERMS),
    INVITATION_DECLINED(NotificationTopic.APPLICATIONS, APPLICANTS),
    TERMS_CHANGED(NotificationTopic.TERMS, DEAL_TERMS),
    TERMS_ACCEPTED(NotificationTopic.TERMS, DEAL_TERMS),
    TERMS_LOCKED(NotificationTopic.TERMS, DEAL_WORK),
    DEAL_CANCELLED(NotificationTopic.TERMS, DEAL_TERMS),
    DEAL_COMPLETED(NotificationTopic.TERMS, DEAL_WORK),
    DISPUTE_RAISED(NotificationTopic.TERMS, DEAL_TERMS),
    DISPUTE_WITHDRAWN(NotificationTopic.TERMS, DEAL_TERMS),
    DISPUTE_SETTLED(NotificationTopic.TERMS, DEAL_TERMS),
    CAMPAIGN_CLOSED_BY_ADMIN(NotificationTopic.APPLICATIONS, CAMPAIGN),
    DELIVERABLE_SUBMITTED(NotificationTopic.DELIVERABLES, DEAL_WORK),
    DELIVERABLE_APPROVED(NotificationTopic.DELIVERABLES, DEAL_WORK),
    CHANGES_REQUESTED(NotificationTopic.DELIVERABLES, DEAL_WORK),
    PAYMENT_MARKED_PAID(NotificationTopic.PAYMENTS, DEAL_WORK),
    PAYMENT_UNMARKED(NotificationTopic.PAYMENTS, DEAL_WORK),
    PAYMENT_NOT_RECEIVED(NotificationTopic.PAYMENTS, DEAL_WORK),
    PAYMENT_CONFIRMED(NotificationTopic.PAYMENTS, DEAL_WORK),
    PAYMENT_AUTO_CONFIRMED(NotificationTopic.PAYMENTS, DEAL_WORK),
    PAYMENT_OVERDUE(NotificationTopic.PAYMENTS, PAYMENTS),
    PAYMENT_DUE_SOON(NotificationTopic.PAYMENTS, DEAL_WORK),
    PAYMENT_CONFIRM_SOON(NotificationTopic.PAYMENTS, DEAL_WORK),
    MESSAGE_RECEIVED(NotificationTopic.MESSAGES, DEAL_MESSAGES),
    ACCOUNT_APPROVED(NotificationTopic.ACCOUNT, PROFILE),
    ACCOUNT_REJECTED(NotificationTopic.ACCOUNT, PROFILE),
    ACCOUNT_TO_REVIEW(NotificationTopic.ACCOUNT, ADMIN_USERS),
    /** FR-29 (V038): a platform refused a connected account's token; {@code detail} is the platform. Always emailed. */
    PLATFORM_DISCONNECTED(NotificationTopic.ACCOUNT, PROFILE);

    /** The page a notice opens; the website's {@code Notification.target}. */
    public enum Target {
        DEAL_TERMS, DEAL_WORK, DEAL_MESSAGES, CAMPAIGN, APPLICANTS, APPLICATIONS, PAYMENTS, PROFILE, ADMIN_USERS
    }

    private static final Map<String, NotificationKind> BY_JSON = Arrays.stream(values())
            .collect(Collectors.toMap(NotificationKind::json, Function.identity()));

    private final NotificationTopic topic;
    private final Target target;

    NotificationKind(NotificationTopic topic, Target target) {
        this.topic = topic;
        this.target = target;
    }

    public NotificationTopic topic() {
        return topic;
    }

    public Target target() {
        return target;
    }

    /** As stored in {@code notifications.kind} and sent to the website. */
    public String json() {
        return name().toLowerCase(Locale.ROOT);
    }

    public static Optional<NotificationKind> find(String json) {
        return Optional.ofNullable(BY_JSON.get(json));
    }
}
