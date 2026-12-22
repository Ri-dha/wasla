package iq.wasla.campaigns;

import java.util.UUID;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** PRD C4, C6: the signed-in creator's own applications and invitations. */
@RestController
@RequestMapping("/api/v1/me/applications")
@PreAuthorize("hasRole('CREATOR')")
class MyApplicationsController {

    private final ApplicationService service;

    MyApplicationsController(ApplicationService service) {
        this.service = service;
    }

    @GetMapping
    MyApplicationsView list() {
        return service.listMine();
    }

    @PostMapping("/{id}/withdraw")
    ApplicationView withdraw(@PathVariable String id) {
        return service.withdraw(applicationId(id));
    }

    /** With no price the campaign's lower budget is taken. */
    @PostMapping("/{id}/accept-invitation")
    ApplicationView acceptInvitation(@PathVariable String id, @RequestBody(required = false) AcceptInvitationRequest body) {
        return service.acceptInvitation(applicationId(id), body);
    }

    @PostMapping("/{id}/decline-invitation")
    ApplicationView declineInvitation(@PathVariable String id) {
        return service.declineInvitation(applicationId(id));
    }

    private static UUID applicationId(String id) {
        try {
            return UUID.fromString(id);
        } catch (IllegalArgumentException e) {
            throw ApplicationService.notFound();
        }
    }
}
