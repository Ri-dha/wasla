package iq.wasla.deals;

import java.util.List;

import iq.wasla.common.web.ApiException;
import iq.wasla.deals.DealViews.AdminDealRowView;
import iq.wasla.deals.DealViews.DealDetailView;

import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Schema;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** PRD AD2, FR-03, FR-24: every deal for an admin, who reads them and settles disputes, nothing else. */
@RestController
@PreAuthorize("hasRole('ADMIN')")
class AdminDealController {

    private final DealService service;
    private final DisputeService disputes;

    AdminDealController(DealService service, DisputeService disputes) {
        this.service = service;
        this.disputes = disputes;
    }

    /** Disputed deals first, the longest waiting first, then the newest. */
    @GetMapping("/api/v1/admin/deals")
    List<AdminDealRowView> list(
            @Parameter(schema = @Schema(allowableValues = {"negotiating", "active", "in_review", "completed", "cancelled",
                    "disputed"}))
            @RequestParam(required = false) String state,
            @RequestParam(required = false) Boolean disputesOnly,
            @RequestParam(required = false) String text) {
        DealState wanted = state == null || state.isBlank() ? null : DealState.parse(state.strip())
                .orElseThrow(() -> ApiException.invalidField("state", "Unknown deal state"));
        return service.adminList(wanted, Boolean.TRUE.equals(disputesOnly), text);
    }

    /** The record its two sides see; nothing in {@code can} is true but {@code settleDispute}. */
    @GetMapping("/api/v1/admin/deals/{id}")
    DealDetailView get(@PathVariable String id) {
        return service.get(DealController.dealId(id));
    }

    /** Back to work, completed or cancelled, with a note both sides read. */
    @PostMapping("/api/v1/admin/deals/{id}/settle")
    DealDetailView settle(@PathVariable String id, @RequestBody(required = false) DisputeService.SettleRequest body) {
        return disputes.settle(DealController.dealId(id), body);
    }
}
