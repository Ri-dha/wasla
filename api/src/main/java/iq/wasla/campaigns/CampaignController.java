package iq.wasla.campaigns;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

/** FR-03, FR-09: one campaign by id, and the admin's close. */
@RestController
class CampaignController {

    private final CampaignService service;

    CampaignController(CampaignService service) {
        this.service = service;
    }

    @GetMapping("/api/v1/campaigns/{id}")
    CampaignDetailView get(@PathVariable String id, Authentication authentication) {
        boolean admin = authentication.getAuthorities().stream().anyMatch(a -> "ROLE_ADMIN".equals(a.getAuthority()));
        return service.detail(MyCampaignsController.campaignId(id), admin);
    }

    @PostMapping("/api/v1/admin/campaigns/{id}/close")
    @PreAuthorize("hasRole('ADMIN')")
    CampaignView closeAsAdmin(@PathVariable String id) {
        return service.closeAsAdmin(MyCampaignsController.campaignId(id));
    }
}
