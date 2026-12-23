package iq.wasla.deals;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.UUID;

import iq.wasla.campaigns.CampaignRules;
import iq.wasla.common.web.ApiException;
import iq.wasla.deals.DealViews.PaymentListView;
import iq.wasla.deals.DealViews.PaymentView;
import iq.wasla.deals.PaymentService.MarkPaidRequest;
import iq.wasla.deals.PaymentService.NotReceivedRequest;

import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Schema;

import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** PRD P1 to P4, FR-26, FR-27: the brand marks paid and takes back, the creator confirms or reports; an admin only reads. */
@RestController
class PaymentController {

    private static final MediaType CSV = new MediaType("text", "csv", StandardCharsets.UTF_8);

    private final PaymentService service;
    private final Clock clock;

    PaymentController(PaymentService service, Clock clock) {
        this.service = service;
        this.clock = clock;
    }

    @PostMapping("/api/v1/payments/{id}/mark-paid")
    @PreAuthorize("hasRole('BRAND')")
    PaymentView markPaid(@PathVariable String id, @RequestBody(required = false) MarkPaidRequest body) {
        return service.markPaid(paymentId(id), body);
    }

    @PostMapping("/api/v1/payments/{id}/unmark")
    @PreAuthorize("hasRole('BRAND')")
    PaymentView unmark(@PathVariable String id) {
        return service.unmark(paymentId(id));
    }

    @PostMapping("/api/v1/payments/{id}/confirm")
    @PreAuthorize("hasRole('CREATOR')")
    PaymentView confirm(@PathVariable String id) {
        return service.confirm(paymentId(id));
    }

    @PostMapping("/api/v1/payments/{id}/not-received")
    @PreAuthorize("hasRole('CREATOR')")
    PaymentView notReceived(@PathVariable String id, @RequestBody(required = false) NotReceivedRequest body) {
        return service.reportNotReceived(paymentId(id), body);
    }

    /** The signed-in brand's or creator's payments; an admin gets every payment. */
    @GetMapping("/api/v1/me/payments")
    PaymentListView list(
            @Parameter(schema = @Schema(allowableValues = {"pending", "marked_paid", "confirmed", "overdue"}))
            @RequestParam(required = false) String state) {
        return service.list(filter(state));
    }

    /** The same rows as a file: UTF-8 with a byte order mark, a header row, ISO dates, whole IQD. */
    @GetMapping("/api/v1/me/payments.csv")
    ResponseEntity<byte[]> csv(
            @Parameter(schema = @Schema(allowableValues = {"pending", "marked_paid", "confirmed", "overdue"}))
            @RequestParam(required = false) String state) {
        byte[] file = PaymentCsv.of(service.list(filter(state)).rows());
        return ResponseEntity.ok()
                .contentType(CSV)
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                        .filename("wasla-payments-" + CampaignRules.today(clock) + ".csv").build().toString())
                .header(HttpHeaders.CACHE_CONTROL, "private, no-store")
                .body(file);
    }

    private static PaymentService.Filter filter(String state) {
        if (state == null || state.isBlank()) {
            return null;
        }
        return PaymentService.Filter.parse(state.strip()).orElseThrow(
                () -> ApiException.invalidField("state", "Choose pending, marked_paid, confirmed or overdue"));
    }

    private static UUID paymentId(String id) {
        try {
            return UUID.fromString(id);
        } catch (IllegalArgumentException e) {
            throw PaymentService.notFound();
        }
    }
}
