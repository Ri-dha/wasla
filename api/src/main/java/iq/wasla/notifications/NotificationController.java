package iq.wasla.notifications;

import java.util.UUID;

import iq.wasla.notifications.NotificationViews.NotificationPage;
import iq.wasla.notifications.NotificationViews.PrefsRequest;
import iq.wasla.notifications.NotificationViews.PrefsView;
import iq.wasla.notifications.NotificationViews.UnreadCountView;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** PRD N1, FR-30: the bell, the Notifications page and the email switches in Settings. */
@RestController
class NotificationController {

    private final NotificationService service;

    NotificationController(NotificationService service) {
        this.service = service;
    }

    /** Newest first. {@code page} is 1-based; {@code pageSize} is 20 unless given, 100 at most. */
    @GetMapping("/api/v1/me/notifications")
    NotificationPage list(@RequestParam(defaultValue = "1") int page, @RequestParam(defaultValue = "0") int pageSize) {
        return service.list(page, pageSize);
    }

    @GetMapping("/api/v1/me/notifications/unread-count")
    UnreadCountView unreadCount() {
        return service.unreadCount();
    }

    @PostMapping("/api/v1/me/notifications/{id}/read")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void markRead(@PathVariable String id) {
        UUID notificationId;
        try {
            notificationId = UUID.fromString(id);
        } catch (IllegalArgumentException e) {
            throw NotificationService.notFound();
        }
        service.markRead(notificationId);
    }

    @PostMapping("/api/v1/me/notifications/read-all")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void markAllRead() {
        service.markAllRead();
    }

    @GetMapping("/api/v1/me/notification-prefs")
    PrefsView prefs() {
        return service.prefs();
    }

    @PutMapping("/api/v1/me/notification-prefs")
    PrefsView setPrefs(@RequestBody(required = false) PrefsRequest body) {
        return service.setPrefs(body);
    }
}
