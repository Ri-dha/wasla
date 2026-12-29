package iq.wasla.campaigns;

import java.util.UUID;
import java.util.function.Function;

import iq.wasla.campaigns.ApplicationReviewService.Sort;
import iq.wasla.campaigns.ApplicationReviewService.Tab;
import iq.wasla.common.web.ApiException;
import iq.wasla.profiles.Platform;

import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Schema;

import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** PRD C5, C6, FR-13, FR-14: the signed-in brand reviews the applications on its own campaigns and invites creators. */
@RestController
@PreAuthorize("hasRole('BRAND')")
class ApplicationReviewController {

    private final ApplicationReviewService service;

    ApplicationReviewController(ApplicationReviewService service) {
        this.service = service;
    }

    /** Opening the list marks the campaign's applications as seen. */
    @GetMapping("/api/v1/me/campaigns/{id}/applications")
    ApplicantListView list(@PathVariable String id,
            @Parameter(schema = @Schema(allowableValues = {"applicants", "shortlist", "invited", "rejected"}))
            @RequestParam(required = false) String tab,
            @RequestParam(required = false) String text,
            @Parameter(schema = @Schema(allowableValues = {"instagram", "tiktok", "youtube"}))
            @RequestParam(required = false) String platform,
            @Parameter(schema = @Schema(allowableValues = {"newest", "price", "followers", "engagement"}))
            @RequestParam(required = false) String sort,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "" + ApplicationReviewService.DEFAULT_PAGE_SIZE) int pageSize) {
        return service.list(MyCampaignsController.campaignId(id), new ApplicationReviewService.Query(
                blank(tab) ? Tab.APPLICANTS : switch (tab.strip()) {
                    case "applicants" -> Tab.APPLICANTS;
                    case "shortlist" -> Tab.SHORTLIST;
                    case "invited" -> Tab.INVITED;
                    case "rejected" -> Tab.REJECTED;
                    default -> throw ApiException.invalidField("tab", "Choose applicants, shortlist, invited or rejected");
                },
                text,
                blank(platform) ? null : Platform.parse(platform.strip())
                        .orElseThrow(() -> ApiException.invalidField("platform", "Choose instagram, tiktok or youtube")),
                blank(sort) ? Sort.NEWEST : switch (sort.strip()) {
                    case "newest" -> Sort.NEWEST;
                    case "price" -> Sort.PRICE;
                    case "followers" -> Sort.FOLLOWERS;
                    case "engagement" -> Sort.ENGAGEMENT;
                    default -> throw ApiException.invalidField("sort", "Choose newest, price, followers or engagement");
                },
                page, pageSize));
    }

    @PostMapping("/api/v1/me/campaigns/{id}/invitations")
    @ResponseStatus(HttpStatus.CREATED)
    ApplicationView invite(@PathVariable String id, @RequestBody(required = false) InviteRequest body) {
        return service.invite(MyCampaignsController.campaignId(id), body);
    }

    @PostMapping("/api/v1/me/applications/{id}/shortlist")
    ApplicationView shortlist(@PathVariable String id) {
        return on(id, service::shortlist);
    }

    @PostMapping("/api/v1/me/applications/{id}/unshortlist")
    ApplicationView unshortlist(@PathVariable String id) {
        return on(id, service::unshortlist);
    }

    @PostMapping("/api/v1/me/applications/{id}/accept")
    ApplicationView accept(@PathVariable String id) {
        return on(id, service::accept);
    }

    @PostMapping("/api/v1/me/applications/{id}/reject")
    ApplicationView reject(@PathVariable String id) {
        return on(id, service::reject);
    }

    private static ApplicationView on(String id, Function<UUID, ApplicationView> move) {
        UUID applicationId;
        try {
            applicationId = UUID.fromString(id);
        } catch (IllegalArgumentException e) {
            throw ApplicationService.notFound();
        }
        return move.apply(applicationId);
    }

    private static boolean blank(String value) {
        return value == null || value.isBlank();
    }
}
