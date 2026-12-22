package iq.wasla.profiles;

import java.math.BigDecimal;

import iq.wasla.common.web.ApiException;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** PRD S1, FR-15: creator search, for brands and admins. */
@RestController
class CreatorSearchController {

    private static final BigDecimal MAX_PRICE = BigDecimal.valueOf(1_000_000_000_000L);

    private final CreatorSearchService service;

    CreatorSearchController(CreatorSearchService service) {
        this.service = service;
    }

    /** {@code priceMax} is whole IQD: creators with a rate at or under it. {@code saved=true} keeps the brand's saved creators. */
    @GetMapping("/api/v1/creators")
    @PreAuthorize("hasAnyRole('BRAND', 'ADMIN')")
    CreatorSearchView search(@RequestParam(required = false) String text,
            @RequestParam(required = false) String niche,
            @RequestParam(required = false) String country,
            @RequestParam(required = false) String language,
            @RequestParam(required = false) BigDecimal priceMax,
            @RequestParam(defaultValue = "false") boolean saved,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "" + CreatorSearchService.DEFAULT_PAGE_SIZE) int pageSize,
            Authentication authentication) {
        if (priceMax != null && (priceMax.signum() <= 0 || priceMax.stripTrailingZeros().scale() > 0
                || priceMax.compareTo(MAX_PRICE) > 0)) {
            throw ApiException.invalidField("priceMax", "Enter a price in whole dinars");
        }
        return service.search(new CreatorSearchService.Query(text, niche, country, language,
                priceMax == null ? null : priceMax.longValueExact(), saved, page, pageSize),
                authentication.getAuthorities().stream().anyMatch(a -> "ROLE_ADMIN".equals(a.getAuthority())));
    }
}
