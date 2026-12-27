package iq.wasla.campaigns;

import iq.wasla.campaigns.CampaignBrowseService.BudgetBand;
import iq.wasla.campaigns.CampaignBrowseService.Sort;
import iq.wasla.campaigns.CampaignListingView.CampaignPage;
import iq.wasla.common.web.ApiException;
import iq.wasla.profiles.Platform;

import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Schema;

import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** FR-03, FR-09, FR-10, FR-11: browsing, one campaign by id, applying, and the admin's close. */
@RestController
class CampaignController {

    private final CampaignService service;
    private final CampaignBrowseService browsing;
    private final ApplicationService applications;

    CampaignController(CampaignService service, CampaignBrowseService browsing, ApplicationService applications) {
        this.service = service;
        this.browsing = browsing;
        this.applications = applications;
    }

    @GetMapping("/api/v1/campaigns")
    @PreAuthorize("hasRole('CREATOR')")
    CampaignPage browse(@RequestParam(required = false) String text,
            @Parameter(schema = @Schema(allowableValues = {"instagram", "tiktok", "youtube"}))
            @RequestParam(required = false) String platform,
            @RequestParam(required = false) String niche,
            @Parameter(schema = @Schema(allowableValues = {"up_to_500k", "500k_to_1m", "over_1m"}))
            @RequestParam(required = false) String budget,
            @RequestParam(required = false) String country,
            @Parameter(schema = @Schema(allowableValues = {"closing_soon", "newest", "highest_budget"}))
            @RequestParam(required = false) String sort,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "" + CampaignBrowseService.DEFAULT_PAGE_SIZE) int pageSize) {
        return browsing.browse(new CampaignBrowseService.Query(text,
                blank(platform) ? null : Platform.parse(platform.strip())
                        .orElseThrow(() -> ApiException.invalidField("platform", "Choose Instagram, TikTok or YouTube")),
                niche,
                blank(budget) ? null : switch (budget.strip()) {
                    case "up_to_500k" -> BudgetBand.UP_TO_500K;
                    case "500k_to_1m" -> BudgetBand.FROM_500K_TO_1M;
                    case "over_1m" -> BudgetBand.OVER_1M;
                    default -> throw ApiException.invalidField("budget", "Choose up_to_500k, 500k_to_1m or over_1m");
                },
                country,
                blank(sort) ? Sort.CLOSING_SOON : switch (sort.strip()) {
                    case "closing_soon" -> Sort.CLOSING_SOON;
                    case "newest" -> Sort.NEWEST;
                    case "highest_budget" -> Sort.HIGHEST_BUDGET;
                    default -> throw ApiException.invalidField("sort", "Choose closing_soon, newest or highest_budget");
                },
                page, pageSize));
    }

    @GetMapping("/api/v1/campaigns/{id}")
    CampaignDetailView get(@PathVariable String id, Authentication authentication) {
        return service.detail(MyCampaignsController.campaignId(id), hasRole(authentication, "ADMIN"),
                hasRole(authentication, "CREATOR"));
    }

    @PostMapping("/api/v1/campaigns/{id}/applications")
    @PreAuthorize("hasRole('CREATOR')")
    @ResponseStatus(HttpStatus.CREATED)
    ApplicationView apply(@PathVariable String id, @RequestBody(required = false) ApplyRequest body) {
        return applications.apply(MyCampaignsController.campaignId(id), body);
    }

    record AdminCloseRequest(String note) {
    }

    /** FR-09: only an open campaign; the note is required and its brand is told. Applicants stay decidable, as after the brand's own close. */
    @PostMapping("/api/v1/admin/campaigns/{id}/close")
    @PreAuthorize("hasRole('ADMIN')")
    CampaignView closeAsAdmin(@PathVariable String id, @RequestBody(required = false) AdminCloseRequest body) {
        return service.closeAsAdmin(MyCampaignsController.campaignId(id), body == null ? null : body.note());
    }

    private static boolean hasRole(Authentication authentication, String role) {
        return authentication.getAuthorities().stream().anyMatch(a -> ("ROLE_" + role).equals(a.getAuthority()));
    }

    private static boolean blank(String value) {
        return value == null || value.isBlank();
    }
}
