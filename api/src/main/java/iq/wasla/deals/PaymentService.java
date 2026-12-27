package iq.wasla.deals;

import java.time.Clock;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.stream.Collectors;

import iq.wasla.campaigns.Campaign;
import iq.wasla.campaigns.CampaignRepository;
import iq.wasla.campaigns.CampaignRules;
import iq.wasla.common.audit.AuditLogService;
import iq.wasla.common.security.CurrentUser;
import iq.wasla.common.web.ApiException;
import iq.wasla.deals.DealViews.CampaignRef;
import iq.wasla.deals.DealViews.DealRef;
import iq.wasla.deals.DealViews.PaymentListView;
import iq.wasla.deals.DealViews.PaymentRowView;
import iq.wasla.deals.DealViews.PaymentView;
import iq.wasla.files.FilePurpose;
import iq.wasla.files.FileService;
import iq.wasla.files.FileView;
import iq.wasla.payments.Payment;
import iq.wasla.payments.PaymentRepository;
import iq.wasla.payments.PaymentState;
import iq.wasla.profiles.BrandProfile;
import iq.wasla.profiles.BrandProfileRepository;
import iq.wasla.profiles.BrandProfileService;
import iq.wasla.profiles.BrandRefView;
import iq.wasla.profiles.CreatorProfile;
import iq.wasla.profiles.CreatorProfileRepository;
import iq.wasla.profiles.CreatorProfileService;
import iq.wasla.profiles.CreatorRefView;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * PRD P1 to P4, FR-25 to FR-27: the deal's brand marks a payment paid and may take that back; its
 * creator confirms it or reports it as not received; and the payments list across the viewer's
 * deals. No money moves through Wasla. Row-level security hides a payment from anyone outside its deal.
 */
@Service
class PaymentService {

    static final int MAX_REFERENCE_LENGTH = 120;
    static final int MAX_NOTE_LENGTH = 500;

    /** The states the list filters by; overdue is a pending payment past its due date. */
    enum Filter {
        PENDING, MARKED_PAID, CONFIRMED, OVERDUE;

        static Optional<Filter> parse(String value) {
            for (Filter filter : values()) {
                if (filter.name().equalsIgnoreCase(value)) {
                    return Optional.of(filter);
                }
            }
            return Optional.empty();
        }

        String json() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    record MarkPaidRequest(String reference, String receiptFileId) {
    }

    record NotReceivedRequest(String note) {
    }

    private final PaymentRepository payments;
    private final DealRepository deals;
    private final CampaignRepository campaigns;
    private final BrandProfileRepository brandProfiles;
    private final CreatorProfileRepository creatorProfiles;
    private final BrandProfileService brands;
    private final CreatorProfileService creators;
    private final DealParties parties;
    private final DealCompletion completion;
    private final FileService files;
    private final AuditLogService audit;
    private final int autoConfirmDays;
    private final TransactionTemplate tx;
    private final Clock clock;

    PaymentService(PaymentRepository payments, DealRepository deals, CampaignRepository campaigns,
            BrandProfileRepository brandProfiles, CreatorProfileRepository creatorProfiles, BrandProfileService brands,
            CreatorProfileService creators, DealParties parties, DealCompletion completion, FileService files,
            AuditLogService audit, @Value("${wasla.payments.auto-confirm-days}") int autoConfirmDays, TransactionTemplate tx,
            Clock clock) {
        this.payments = payments;
        this.deals = deals;
        this.campaigns = campaigns;
        this.brandProfiles = brandProfiles;
        this.creatorProfiles = creatorProfiles;
        this.brands = brands;
        this.creators = creators;
        this.parties = parties;
        this.completion = completion;
        this.files = files;
        this.audit = audit;
        this.autoConfirmDays = autoConfirmDays;
        this.tx = tx;
        this.clock = clock;
    }

    /** FR-26: whatever the payment's trigger or due date. Marking again drops the creator's "not received" note. */
    PaymentView markPaid(UUID paymentId, MarkPaidRequest request) {
        UUID userId = CurrentUser.id();
        return act(paymentId, Party.BRAND, PaymentState.PENDING, payment -> {
            String reference = request == null || request.reference() == null ? "" : request.reference().strip();
            if (reference.length() > MAX_REFERENCE_LENGTH) {
                throw ApiException.invalidField("reference", "Keep the reference to " + MAX_REFERENCE_LENGTH + " characters");
            }
            // Inside this transaction the file is read as the brand, who reads only their own.
            String fileId = request == null ? null : request.receiptFileId();
            UUID receipt = fileId == null || fileId.isBlank() ? null
                    : files.requireOwnedFile(parse(fileId), userId, FilePurpose.PAYMENT_RECEIPT).getId();
            payment.markPaid(reference.isEmpty() ? null : reference, receipt, clock.instant());
        }, "marked_paid");
    }

    /** Until the creator confirms, the brand may take "marked paid" back; the reference and receipt go with it. */
    PaymentView unmark(UUID paymentId) {
        return act(paymentId, Party.BRAND, PaymentState.MARKED_PAID, Payment::takeBack, "unmarked");
    }

    /** FR-26: final. FR-22: the last confirmation may complete the deal. */
    PaymentView confirm(UUID paymentId) {
        PaymentView confirmed = act(paymentId, Party.CREATOR, PaymentState.MARKED_PAID,
                payment -> payment.confirm(clock.instant()), "confirmed");
        completion.settle(confirmed.dealId());
        return confirmed;
    }

    /** The money has not arrived: back to pending, with a note the brand reads until it marks the payment paid again. */
    PaymentView reportNotReceived(UUID paymentId, NotReceivedRequest request) {
        return act(paymentId, Party.CREATOR, PaymentState.MARKED_PAID, payment -> {
            String note = request == null || request.note() == null ? "" : request.note().strip();
            if (note.isEmpty() || note.length() > MAX_NOTE_LENGTH) {
                throw ApiException.invalidField("note", "Write what is missing, in up to " + MAX_NOTE_LENGTH + " characters");
            }
            payment.reportNotReceived(note);
        }, "not_received");
    }

    /** Locks the deal, lets {@code move} change a payment that is in {@code from}, and writes the audit row. */
    private PaymentView act(UUID paymentId, Party actor, PaymentState from, Consumer<Payment> move, String action) {
        UUID userId = CurrentUser.id();
        return tx.execute(s -> {
            UUID dealId = payments.findDealIdById(paymentId).orElseThrow(PaymentService::notFound);
            Deal deal = deals.findByIdForUpdate(dealId).orElseThrow(PaymentService::notFound);
            Payment payment = payments.findById(paymentId).orElseThrow(PaymentService::notFound);
            if (parties.of(deal, userId).orElse(null) != actor) {
                throw new ApiException(HttpStatus.FORBIDDEN, "not_allowed",
                        "Only the deal's " + actor.json() + " may do this");
            }
            if (deal.getState() != DealState.ACTIVE && deal.getState() != DealState.IN_REVIEW) {
                throw invalidState("A payment of a deal that is " + deal.getState().json() + " cannot change");
            }
            if (payment.getState() != from) {
                throw invalidState("This cannot be done to a payment that is " + payment.getState().json());
            }
            move.accept(payment);
            payments.saveAndFlush(payment);
            audit.record("payment", payment.getId(), action, from.name(), payment.getState().name());
            UUID receipt = payment.getReceiptFileId();
            return PaymentView.of(payment, deal, actor, CampaignRules.today(clock), autoConfirmDays,
                    receipt == null ? null : files.views(List.of(receipt)).get(receipt));
        });
    }

    /**
     * PRD P4, FR-27: every payment the viewer reads on a deal that was not cancelled; an admin reads
     * all. Overdue first, then marked paid, pending and confirmed; open payments soonest first.
     * FR-24: a payment closed by an admin is listed last and counts in no total.
     */
    PaymentListView list(Filter filter) {
        record Loaded(List<Payment> payments, Map<UUID, Deal> deals, Map<UUID, String> campaignTitles,
                Map<UUID, FileView> receipts, UUID myBrandProfile, UUID myCreatorProfile, LocalDate today) {
        }
        UUID userId = CurrentUser.id();
        Loaded loaded = tx.execute(s -> {
            List<Payment> all = payments.findAll();
            Map<UUID, Deal> running = deals.findAllById(all.stream().map(Payment::getDealId).collect(Collectors.toSet()))
                    .stream().filter(deal -> deal.getState() != DealState.CANCELLED)
                    .collect(Collectors.toMap(Deal::getId, Function.identity()));
            List<Payment> counted = all.stream().filter(payment -> running.containsKey(payment.getDealId())).toList();
            return new Loaded(counted, running,
                    campaigns.findAllById(running.values().stream().map(Deal::getCampaignId).collect(Collectors.toSet()))
                            .stream().collect(Collectors.toMap(Campaign::getId, Campaign::getTitle)),
                    files.views(counted.stream().map(Payment::getReceiptFileId).filter(Objects::nonNull).toList()),
                    brandProfiles.findByUserId(userId).map(BrandProfile::getId).orElse(null),
                    creatorProfiles.findByUserId(userId).map(CreatorProfile::getId).orElse(null),
                    CampaignRules.today(clock));
        });
        Map<UUID, BrandRefView> brandRefs = brands.refs(ids(loaded.deals().values(), Deal::getBrandProfileId));
        Map<UUID, CreatorRefView> creatorRefs = creators.refs(ids(loaded.deals().values(), Deal::getCreatorProfileId));
        Map<UUID, Long> perDeal = loaded.payments().stream()
                .collect(Collectors.groupingBy(Payment::getDealId, Collectors.counting()));
        LocalDate today = loaded.today();

        List<PaymentRowView> rows = loaded.payments().stream().map(payment -> {
            Deal deal = loaded.deals().get(payment.getDealId());
            Party viewer = deal.getBrandProfileId().equals(loaded.myBrandProfile()) ? Party.BRAND
                    : deal.getCreatorProfileId().equals(loaded.myCreatorProfile()) ? Party.CREATOR : null;
            return new PaymentRowView(
                    PaymentView.of(payment, deal, viewer, today, autoConfirmDays,
                            payment.getReceiptFileId() == null ? null : loaded.receipts().get(payment.getReceiptFileId())),
                    perDeal.get(deal.getId()).intValue(), new DealRef(deal.getId(), deal.getState()),
                    new CampaignRef(deal.getCampaignId(), loaded.campaignTitles().getOrDefault(deal.getCampaignId(), "")),
                    deal.shown(brandRefs.get(deal.getBrandProfileId())),
                    deal.shown(creatorRefs.get(deal.getCreatorProfileId())),
                    payment.isOverdue(today) ? ChronoUnit.DAYS.between(payment.getDueDate(), today) : 0);
        }).filter(row -> filter == null || row.payment().state().equals(filter.json())).sorted(ORDER).toList();
        return new PaymentListView(rows, DealService.totals(loaded.payments(),
                loaded.payments().stream().mapToLong(Payment::getAmount).sum(), today));
    }

    private static final List<String> STATE_ORDER = List.of("overdue", "marked_paid", "pending", "confirmed");

    // A payment closed by an admin asks for nothing more: it sorts with the confirmed ones.
    private static final Comparator<PaymentRowView> ORDER = Comparator
            .comparingInt((PaymentRowView row) -> row.payment().closedByAdminAt() != null ? STATE_ORDER.size()
                    : STATE_ORDER.indexOf(row.payment().state()))
            .thenComparing((a, b) -> a.payment().state().equals("confirmed") || a.payment().closedByAdminAt() != null
                    ? b.payment().dueDate().compareTo(a.payment().dueDate())
                    : a.payment().dueDate().compareTo(b.payment().dueDate()))
            .thenComparing(row -> row.deal().id())
            .thenComparingInt(row -> row.payment().sequence());

    private static Set<UUID> ids(Collection<Deal> deals, Function<Deal, UUID> id) {
        return deals.stream().map(id).collect(Collectors.toSet());
    }

    private static UUID parse(String id) {
        try {
            return UUID.fromString(id.strip());
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private static ApiException invalidState(String message) {
        return new ApiException(HttpStatus.CONFLICT, "invalid_state", message);
    }

    static ApiException notFound() {
        return new ApiException(HttpStatus.NOT_FOUND, "payment_not_found", "Payment not found");
    }
}
