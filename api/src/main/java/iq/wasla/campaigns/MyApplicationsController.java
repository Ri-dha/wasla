package iq.wasla.campaigns;

import java.util.UUID;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** PRD C4: the signed-in creator's own applications. */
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
        try {
            return service.withdraw(UUID.fromString(id));
        } catch (IllegalArgumentException e) {
            throw ApplicationService.notFound();
        }
    }
}
