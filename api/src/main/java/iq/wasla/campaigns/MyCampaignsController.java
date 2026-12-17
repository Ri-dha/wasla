package iq.wasla.campaigns;

import java.util.UUID;

import iq.wasla.common.web.ApiException;

import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** PRD C1, C2, FR-08: the signed-in brand's own campaigns. */
@RestController
@RequestMapping("/api/v1/me/campaigns")
@PreAuthorize("hasRole('BRAND')")
class MyCampaignsController {

    private final CampaignService service;

    MyCampaignsController(CampaignService service) {
        this.service = service;
    }

    @GetMapping
    BrandCampaignListView list(@RequestParam(required = false) String state) {
        if (state == null || state.isBlank()) {
            return service.listMine(null);
        }
        return service.listMine(CampaignState.parse(state.strip())
                .orElseThrow(() -> ApiException.invalidField("state", "Choose draft, open, closed or completed")));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    CampaignView create(@RequestBody(required = false) CampaignRequest body) {
        return service.create(body);
    }

    @PutMapping("/{id}")
    CampaignView update(@PathVariable String id, @RequestBody(required = false) CampaignRequest body) {
        return service.update(campaignId(id), body);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void delete(@PathVariable String id) {
        service.delete(campaignId(id));
    }

    @PostMapping("/{id}/publish")
    CampaignView publish(@PathVariable String id) {
        return service.publish(campaignId(id));
    }

    @PostMapping("/{id}/close")
    CampaignView close(@PathVariable String id) {
        return service.close(campaignId(id));
    }

    static UUID campaignId(String id) {
        try {
            return UUID.fromString(id);
        } catch (IllegalArgumentException e) {
            throw CampaignService.notFound();
        }
    }
}
