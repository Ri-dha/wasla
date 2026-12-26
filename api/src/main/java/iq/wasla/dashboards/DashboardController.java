package iq.wasla.dashboards;

import iq.wasla.dashboards.DashboardViews.BrandDashboardView;
import iq.wasla.dashboards.DashboardViews.CreatorDashboardView;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** THE-38 N-06, N-07, FR-03: each side's dashboard; the other role gets 403. */
@RestController
class DashboardController {

    private final DashboardService service;

    DashboardController(DashboardService service) {
        this.service = service;
    }

    @GetMapping("/api/v1/me/dashboard/brand")
    @PreAuthorize("hasRole('BRAND')")
    BrandDashboardView brand() {
        return service.brand();
    }

    @GetMapping("/api/v1/me/dashboard/creator")
    @PreAuthorize("hasRole('CREATOR')")
    CreatorDashboardView creator() {
        return service.creator();
    }
}
