package iq.wasla.deals;

import java.util.UUID;

import iq.wasla.common.web.ApiException;
import iq.wasla.deals.MessageViews.MessagePageView;
import iq.wasla.deals.MessageViews.MessageView;
import iq.wasla.deals.MessageViews.UnreadView;

import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** PRD D6, FR-03, FR-23: a deal's thread for its two parties, and for an admin while the deal is disputed. */
@RestController
class MessageController {

    private final MessageService service;

    MessageController(MessageService service) {
        this.service = service;
    }

    /** Oldest first within the page; pages go backwards from the newest. Marks the thread read for the caller. */
    @GetMapping("/api/v1/deals/{id}/messages")
    MessagePageView list(@PathVariable String id, @RequestParam(required = false) String before,
            @RequestParam(required = false) String limit) {
        UUID dealId = dealId(id);
        UUID cursor = null;
        if (before != null && !before.isBlank()) {
            try {
                cursor = UUID.fromString(before.strip());
            } catch (IllegalArgumentException e) {
                throw ApiException.invalidField("before", "This is not a message of the deal");
            }
        }
        int size = MessageService.DEFAULT_PAGE;
        if (limit != null && !limit.isBlank()) {
            try {
                size = Integer.parseInt(limit.strip());
            } catch (NumberFormatException e) {
                size = 0;
            }
            if (size < 1 || size > MessageService.MAX_PAGE) {
                throw ApiException.invalidField("limit", "Ask for 1 to " + MessageService.MAX_PAGE + " messages");
            }
        }
        return service.list(dealId, cursor, size);
    }

    @PostMapping("/api/v1/deals/{id}/messages")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAnyRole('BRAND', 'CREATOR')")
    MessageView send(@PathVariable String id, @RequestBody(required = false) MessageService.SendRequest body) {
        return service.send(dealId(id), body);
    }

    /** Messages the signed-in user has not read, across their deals. */
    @GetMapping("/api/v1/me/unread-messages")
    UnreadView unread() {
        return service.unreadTotal();
    }

    private static UUID dealId(String id) {
        try {
            return UUID.fromString(id);
        } catch (IllegalArgumentException e) {
            throw DealService.notFound();
        }
    }
}
