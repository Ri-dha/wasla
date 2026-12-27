package iq.wasla.deals;

import java.util.List;
import java.util.UUID;

import iq.wasla.common.web.ApiException;
import iq.wasla.deals.DealViews.DealDetailView;
import iq.wasla.deals.DealViews.DealListView;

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

/** PRD D1, D2, D7, FR-03, FR-24: a deal for its two parties and admins; only the parties act here (an admin settles disputes in {@link AdminDealController}). */
@RestController
class DealController {

    private static final String PARTY = "hasAnyRole('BRAND', 'CREATOR')";

    private final DealService service;
    private final DisputeService disputes;

    DealController(DealService service, DisputeService disputes) {
        this.service = service;
        this.disputes = disputes;
    }

    /** The signed-in brand's or creator's deals; an admin gets every deal. */
    @GetMapping("/api/v1/me/deals")
    DealListView list(
            @Parameter(schema = @Schema(allowableValues = {"all", "negotiating", "active", "in_review", "completed",
                    "cancelled_or_disputed"}))
            @RequestParam(required = false) String tab) {
        if (tab == null || tab.isBlank()) {
            return service.list(DealService.Tab.ALL);
        }
        return service.list(DealService.Tab.parse(tab.strip()).orElseThrow(() -> ApiException.invalidField("tab",
                "Choose all, negotiating, active, in_review, completed or cancelled_or_disputed")));
    }

    @GetMapping("/api/v1/deals/{id}")
    DealDetailView get(@PathVariable String id) {
        return service.get(dealId(id));
    }

    @GetMapping("/api/v1/deals/{id}/terms")
    List<TermsView> versions(@PathVariable String id) {
        return service.versions(dealId(id));
    }

    @PostMapping("/api/v1/deals/{id}/terms")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize(PARTY)
    TermsView editTerms(@PathVariable String id, @RequestBody(required = false) TermsRequest body) {
        return service.editTerms(dealId(id), body);
    }

    @PostMapping("/api/v1/deals/{id}/terms/{version}/accept")
    @PreAuthorize(PARTY)
    DealDetailView acceptTerms(@PathVariable String id, @PathVariable String version) {
        int number;
        try {
            number = Integer.parseInt(version);
        } catch (NumberFormatException e) {
            throw DealService.notFound();
        }
        return service.acceptTerms(dealId(id), number);
    }

    @PostMapping("/api/v1/deals/{id}/cancel")
    @PreAuthorize(PARTY)
    DealDetailView cancel(@PathVariable String id) {
        return service.cancel(dealId(id));
    }

    /** FR-24: either side of a deal that is active or in review; the deal becomes disputed and the admins are told. */
    @PostMapping("/api/v1/deals/{id}/dispute")
    @PreAuthorize(PARTY)
    DealDetailView raiseDispute(@PathVariable String id, @RequestBody(required = false) DisputeService.RaiseRequest body) {
        return disputes.raise(dealId(id), body);
    }

    /** The side that raised the dispute takes it back; the deal returns to the state it had. */
    @PostMapping("/api/v1/deals/{id}/dispute/withdraw")
    @PreAuthorize(PARTY)
    DealDetailView withdrawDispute(@PathVariable String id) {
        return disputes.withdraw(dealId(id));
    }

    static UUID dealId(String id) {
        try {
            return UUID.fromString(id);
        } catch (IllegalArgumentException e) {
            throw DealService.notFound();
        }
    }
}
