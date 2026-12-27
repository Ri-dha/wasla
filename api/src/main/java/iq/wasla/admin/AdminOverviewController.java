package iq.wasla.admin;

import java.util.List;

import iq.wasla.admin.AdminDtos.AuditRowView;
import iq.wasla.admin.AdminDtos.OverviewView;

import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Schema;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** PRD AD1, AD2, FR-03: the admin's overview and the history of one deal, campaign or user. */
@RestController
@PreAuthorize("hasRole('ADMIN')")
class AdminOverviewController {

    private final AdminOverviewService overview;
    private final AdminAuditService audit;

    AdminOverviewController(AdminOverviewService overview, AdminAuditService audit) {
        this.overview = overview;
        this.audit = audit;
    }

    @GetMapping("/api/v1/admin/overview")
    OverviewView overview() {
        return overview.overview();
    }

    /** Oldest first. For a deal, its terms, deliverables and payments too; for a user, their documents' decisions. */
    @GetMapping("/api/v1/admin/audit")
    List<AuditRowView> audit(
            @Parameter(schema = @Schema(allowableValues = {"deal", "campaign", "user"}))
            @RequestParam(required = false) String entityType,
            @RequestParam(required = false) String entityId) {
        return audit.history(entityType, entityId);
    }
}
