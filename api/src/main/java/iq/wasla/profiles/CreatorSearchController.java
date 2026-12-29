package iq.wasla.profiles;

import java.math.BigDecimal;

import iq.wasla.common.web.ApiException;

import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Schema;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** PRD S1, FR-15: creator search, for brands and admins. */
@RestController
class CreatorSearchController {

    private static final BigDecimal MAX_PRICE = BigDecimal.valueOf(1_000_000_000_000L);
    private static final BigDecimal MAX_FOLLOWERS = BigDecimal.valueOf(100_000_000_000L);
    private static final BigDecimal MAX_ENGAGEMENT = BigDecimal.valueOf(100);

    private final CreatorSearchService service;

    CreatorSearchController(CreatorSearchService service) {
        this.service = service;
    }

    /**
     * {@code priceMax} is whole IQD: creators with a rate at or under it. {@code saved=true} keeps the
     * brand's saved creators. {@code platform}: creators with a connected account there.
     * {@code followersMin}, {@code followersMax} and {@code engagementMin} (percent) read that
     * platform's account, or without a platform the creator's account with the most followers.
     * Verified creators come first, then {@code sort}.
     */
    @GetMapping("/api/v1/creators")
    @PreAuthorize("hasAnyRole('BRAND', 'ADMIN')")
    CreatorSearchView search(@RequestParam(required = false) String text,
            @RequestParam(required = false) String niche,
            @RequestParam(required = false) String country,
            @RequestParam(required = false) String language,
            @RequestParam(required = false) BigDecimal priceMax,
            @RequestParam(defaultValue = "false") boolean saved,
            @Parameter(schema = @Schema(allowableValues = {"instagram", "tiktok", "youtube"}))
            @RequestParam(required = false) String platform,
            @RequestParam(required = false) BigDecimal followersMin,
            @RequestParam(required = false) BigDecimal followersMax,
            @RequestParam(required = false) BigDecimal engagementMin,
            @Parameter(schema = @Schema(allowableValues = {"newest", "followers", "engagement"}))
            @RequestParam(required = false) String sort,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "" + CreatorSearchService.DEFAULT_PAGE_SIZE) int pageSize,
            Authentication authentication) {
        if (priceMax != null && (priceMax.signum() <= 0 || priceMax.stripTrailingZeros().scale() > 0
                || priceMax.compareTo(MAX_PRICE) > 0)) {
            throw ApiException.invalidField("priceMax", "Enter a price in whole dinars");
        }
        if (engagementMin != null && (engagementMin.signum() < 0 || engagementMin.compareTo(MAX_ENGAGEMENT) > 0)) {
            throw ApiException.invalidField("engagementMin", "Enter a percentage from 0 to 100");
        }
        Platform on = blank(platform) ? null : Platform.parse(platform.strip())
                .orElseThrow(() -> ApiException.invalidField("platform", "Choose instagram, tiktok or youtube"));
        CreatorSearchService.Sort by = blank(sort) ? CreatorSearchService.Sort.NEWEST : switch (sort.strip()) {
            case "newest" -> CreatorSearchService.Sort.NEWEST;
            case "followers" -> CreatorSearchService.Sort.FOLLOWERS;
            case "engagement" -> CreatorSearchService.Sort.ENGAGEMENT;
            default -> throw ApiException.invalidField("sort", "Choose newest, followers or engagement");
        };
        return service.search(new CreatorSearchService.Query(text, niche, country, language,
                priceMax == null ? null : priceMax.longValueExact(), saved, on, followers("followersMin", followersMin),
                followers("followersMax", followersMax), engagementMin, by, page, pageSize),
                authentication.getAuthorities().stream().anyMatch(a -> "ROLE_ADMIN".equals(a.getAuthority())));
    }

    private static Long followers(String field, BigDecimal value) {
        if (value == null) {
            return null;
        }
        if (value.signum() < 0 || value.stripTrailingZeros().scale() > 0 || value.compareTo(MAX_FOLLOWERS) > 0) {
            throw ApiException.invalidField(field, "Enter a whole number of followers");
        }
        return value.longValueExact();
    }

    private static boolean blank(String value) {
        return value == null || value.isBlank();
    }
}
