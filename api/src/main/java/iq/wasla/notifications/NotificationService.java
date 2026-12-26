package iq.wasla.notifications;

import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import iq.wasla.common.security.CurrentUser;
import iq.wasla.common.web.ApiException;
import iq.wasla.notifications.NotificationViews.NotificationPage;
import iq.wasla.notifications.NotificationViews.NotificationView;
import iq.wasla.notifications.NotificationViews.PrefsRequest;
import iq.wasla.notifications.NotificationViews.PrefsView;
import iq.wasla.notifications.NotificationViews.UnreadCountView;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/** PRD N1, FR-30: the signed-in user's notices and email switches. Row-level security keeps each user to their own. */
@Service
class NotificationService {

    static final int DEFAULT_PAGE_SIZE = 20;
    static final int MAX_PAGE_SIZE = 100;

    private final NotificationRepository notifications;
    private final NotificationPrefs prefs;
    private final int autoConfirmDays;
    private final TransactionTemplate tx;
    private final Clock clock;

    NotificationService(NotificationRepository notifications, NotificationPrefs prefs,
            @Value("${wasla.payments.auto-confirm-days}") int autoConfirmDays, TransactionTemplate tx, Clock clock) {
        this.notifications = notifications;
        this.prefs = prefs;
        this.autoConfirmDays = autoConfirmDays;
        this.tx = tx;
        this.clock = clock;
    }

    NotificationPage list(int page, int pageSize) {
        UUID userId = CurrentUser.id();
        int size = pageSize < 1 ? DEFAULT_PAGE_SIZE : Math.min(pageSize, MAX_PAGE_SIZE);
        int number = Math.max(page, 1);
        return tx.execute(s -> {
            Page<Notification> found = notifications.findByUserIdOrderByEventAtDescIdDesc(userId, PageRequest.of(number - 1, size));
            List<NotificationView> items = found.getContent().stream().map(this::view).toList();
            return new NotificationPage(items, number, size, found.getTotalElements(), found.getTotalPages(),
                    notifications.countByUserIdAndReadAtIsNull(userId));
        });
    }

    UnreadCountView unreadCount() {
        return new UnreadCountView(notifications.countByUserIdAndReadAtIsNull(CurrentUser.id()));
    }

    /** Reading one again changes nothing; someone else's does not exist. */
    void markRead(UUID id) {
        UUID userId = CurrentUser.id();
        tx.executeWithoutResult(s -> {
            if (notifications.markRead(id, userId, clock.instant()) == 0 && !notifications.existsByIdAndUserId(id, userId)) {
                throw notFound();
            }
        });
    }

    void markAllRead() {
        notifications.markAllRead(CurrentUser.id(), clock.instant());
    }

    PrefsView prefs() {
        UUID userId = CurrentUser.id();
        return tx.execute(s -> prefsView(userId));
    }

    PrefsView setPrefs(PrefsRequest request) {
        UUID userId = CurrentUser.id();
        return tx.execute(s -> {
            if (request != null) {
                set(userId, NotificationTopic.APPLICATIONS, request.applications());
                set(userId, NotificationTopic.TERMS, request.terms());
                set(userId, NotificationTopic.DELIVERABLES, request.deliverables());
                set(userId, NotificationTopic.PAYMENTS, request.payments());
                set(userId, NotificationTopic.MESSAGES, request.messages());
            }
            return prefsView(userId);
        });
    }

    static ApiException notFound() {
        return new ApiException(HttpStatus.NOT_FOUND, "not_found", "Notification not found");
    }

    private void set(UUID userId, NotificationTopic topic, Boolean email) {
        if (email != null) {
            prefs.set(userId, topic, email);
        }
    }

    private PrefsView prefsView(UUID userId) {
        Map<NotificationTopic, Boolean> map = prefs.of(userId);
        return new PrefsView(map.get(NotificationTopic.APPLICATIONS), map.get(NotificationTopic.TERMS),
                map.get(NotificationTopic.DELIVERABLES), map.get(NotificationTopic.PAYMENTS), map.get(NotificationTopic.MESSAGES));
    }

    /** A kind this version does not know still shows, and opens the notifications page. */
    private NotificationView view(Notification n) {
        NotificationKind kind = NotificationKind.find(n.getKind()).orElse(null);
        NotificationFacts facts = kind == null
                ? new NotificationFacts(null, null, null, null, null)
                : NotificationFacts.of(kind, n.getParams(), autoConfirmDays);
        return new NotificationView(n.getId(), n.getUserId(), n.getKind(),
                (kind == null ? NotificationTopic.ACCOUNT : kind.topic()).json(), n.getEventAt(), n.getReadAt(),
                facts.actorName(), n.getCampaignId(), facts.campaignTitle(), n.getDealId(), n.getApplicationId(),
                n.getPaymentId(), n.getDeliverableId(), facts.amount(), facts.count(), facts.detail(),
                kind == null ? new NotificationViews.TargetView("notifications", null, null)
                        : NotificationLinks.target(kind, n.getCampaignId(), n.getDealId()));
    }
}
