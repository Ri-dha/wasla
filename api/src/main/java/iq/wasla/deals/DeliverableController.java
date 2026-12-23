package iq.wasla.deals;

import java.util.UUID;

import iq.wasla.deals.DealViews.DeliverableView;
import iq.wasla.deals.DeliverableService.ChangesRequest;
import iq.wasla.deals.DeliverableService.SubmitRequest;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** PRD D3, D4, FR-20, FR-21: the creator submits, the brand approves or asks for changes; an admin does neither. */
@RestController
class DeliverableController {

    private final DeliverableService service;

    DeliverableController(DeliverableService service) {
        this.service = service;
    }

    @PostMapping("/api/v1/deliverables/{id}/submit")
    @PreAuthorize("hasRole('CREATOR')")
    DeliverableView submit(@PathVariable String id, @RequestBody(required = false) SubmitRequest body) {
        return service.submit(deliverableId(id), body);
    }

    @PostMapping("/api/v1/deliverables/{id}/approve")
    @PreAuthorize("hasRole('BRAND')")
    DeliverableView approve(@PathVariable String id) {
        return service.approve(deliverableId(id));
    }

    @PostMapping("/api/v1/deliverables/{id}/request-changes")
    @PreAuthorize("hasRole('BRAND')")
    DeliverableView requestChanges(@PathVariable String id, @RequestBody(required = false) ChangesRequest body) {
        return service.requestChanges(deliverableId(id), body);
    }

    private static UUID deliverableId(String id) {
        try {
            return UUID.fromString(id);
        } catch (IllegalArgumentException e) {
            throw DeliverableService.notFound();
        }
    }
}
