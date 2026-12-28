package iq.wasla.reports;

import iq.wasla.reports.ReportViews.AdminReportView;
import iq.wasla.reports.ReportViews.BrandReportView;
import iq.wasla.reports.ReportViews.CampaignReportView;
import iq.wasla.reports.ReportViews.CreatorReportView;

import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Schema;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * THE-39 RP-01, RP-02, RP-06, RP-10, FR-03: each report answers only its own role. {@code period}
 * defaults to the last 6 months; {@code from} and {@code to} (YYYY-MM-DD, at most 24 months) are
 * for {@code custom}. Months are counted in Baghdad.
 */
@RestController
class ReportController {

    private static final String PERIODS = "this_month, last_6_months (default), this_year or custom";

    private final ReportService reports;
    private final AdminReportService adminReports;

    ReportController(ReportService reports, AdminReportService adminReports) {
        this.reports = reports;
        this.adminReports = adminReports;
    }

    @GetMapping("/api/v1/me/reports/brand")
    @PreAuthorize("hasRole('BRAND')")
    BrandReportView brandReport(
            @Parameter(description = PERIODS, schema = @Schema(allowableValues = {"this_month", "last_6_months", "this_year", "custom"}))
            @RequestParam(required = false) String period,
            @RequestParam(required = false) String from,
            @RequestParam(required = false) String to,
            @RequestParam(required = false) String campaignId,
            @Parameter(schema = @Schema(allowableValues = {"instagram", "tiktok", "youtube"}))
            @RequestParam(required = false) String platform) {
        return reports.brand(period, from, to, campaignId, platform);
    }

    /** The brand's own campaign over its whole life; anyone else's answers 404 {@code campaign_not_found}. */
    @GetMapping("/api/v1/me/reports/campaigns/{id}")
    @PreAuthorize("hasRole('BRAND')")
    CampaignReportView campaignReport(@PathVariable String id) {
        return reports.campaign(id);
    }

    @GetMapping("/api/v1/me/reports/creator")
    @PreAuthorize("hasRole('CREATOR')")
    CreatorReportView creatorReport(
            @Parameter(description = PERIODS, schema = @Schema(allowableValues = {"this_month", "last_6_months", "this_year", "custom"}))
            @RequestParam(required = false) String period,
            @RequestParam(required = false) String from,
            @RequestParam(required = false) String to,
            @Parameter(schema = @Schema(allowableValues = {"instagram", "tiktok", "youtube"}))
            @RequestParam(required = false) String platform) {
        return reports.creator(period, from, to, platform);
    }

    /** {@code cityId} keeps the report to accounts whose profile is in that city. */
    @GetMapping("/api/v1/admin/reports")
    @PreAuthorize("hasRole('ADMIN')")
    AdminReportView adminReport(
            @Parameter(description = PERIODS, schema = @Schema(allowableValues = {"this_month", "last_6_months", "this_year", "custom"}))
            @RequestParam(required = false) String period,
            @RequestParam(required = false) String from,
            @RequestParam(required = false) String to,
            @RequestParam(required = false) String cityId) {
        return adminReports.report(period, from, to, cityId);
    }
}
