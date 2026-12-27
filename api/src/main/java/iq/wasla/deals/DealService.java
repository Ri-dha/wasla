package iq.wasla.deals;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import iq.wasla.campaigns.Campaign;
import iq.wasla.campaigns.CampaignCompletion;
import iq.wasla.campaigns.CampaignRepository;
import iq.wasla.campaigns.CampaignRules;
import iq.wasla.common.audit.AuditLogService;
import iq.wasla.common.security.CurrentUser;
import iq.wasla.common.web.ApiException;
import iq.wasla.deals.DealViews.AdminDealRowView;
import iq.wasla.deals.DealViews.CampaignRef;
import iq.wasla.deals.DealViews.DealDetailView;
import iq.wasla.deals.DealViews.DealListView;
import iq.wasla.deals.DealViews.DealPermissions;
import iq.wasla.deals.DealViews.DealSummaryView;
import iq.wasla.deals.DealViews.DealTabCounts;
import iq.wasla.deals.DealViews.DealView;
import iq.wasla.deals.DealViews.DeliverableView;
import iq.wasla.deals.DealViews.PaymentTotalsView;
import iq.wasla.deals.DealViews.PaymentView;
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
 * PRD D1, D2, D7, FR-03, FR-18, FR-19: the two parties read a deal, edit and accept its terms until
 * they lock, or cancel it while negotiating. Row-level security decides who reads a deal; an admin
 * reads every deal and changes none.
 */
@Service
class DealService {

    enum Tab {
        ALL, NEGOTIATING, ACTIVE, IN_REVIEW, COMPLETED, CANCELLED_OR_DISPUTED;

        static Optional<Tab> parse(String value) {
            for (Tab tab : values()) {
                if (tab.name().equalsIgnoreCase(value)) {
                    return Optional.of(tab);
                }
            }
            return Optional.empty();
        }

        boolean holds(DealState state) {
            return switch (this) {
                case ALL -> true;
                case CANCELLED_OR_DISPUTED -> state == DealState.CANCELLED || state == DealState.DISPUTED;
                default -> state.name().equals(name());
            };
        }
    }

    /** Deals and everything their rows show, read inside one transaction as the viewer. */
    private record Loaded(List<Deal> deals, Map<UUID, ContractTerms> current, ContractTerms previous,
            Map<UUID, List<Deliverable>> deliverables, Map<UUID, FileView> files,
            Map<UUID, List<Payment>> payments, Map<UUID, Integer> unread, Map<UUID, String> campaignTitles,
            Map<UUID, DealDispute> disputes, UUID viewerId, boolean viewerIsAdmin, UUID myBrandProfile,
            UUID myCreatorProfile, LocalDate today) {

        Party party(Deal deal) {
            return deal.getBrandProfileId().equals(myBrandProfile) ? Party.BRAND
                    : deal.getCreatorProfileId().equals(myCreatorProfile) ? Party.CREATOR : null;
        }
    }

    private record Refs(Map<UUID, BrandRefView> brands, Map<UUID, CreatorRefView> creators) {
    }

    private final DealRepository deals;
    private final ContractTermsRepository terms;
    private final DeliverableRepository deliverables;
    private final PaymentRepository payments;
    private final CampaignRepository campaigns;
    private final BrandProfileRepository brandProfiles;
    private final CreatorProfileRepository creatorProfiles;
    private final BrandProfileService brands;
    private final CreatorProfileService creators;
    private final DealParties parties;
    private final FileService files;
    private final DealStateMachine machine;
    private final AuditLogService audit;
    private final CampaignCompletion campaignCompletion;
    private final MessageService messages;
    private final DealDisputeRepository disputes;
    private final int autoConfirmDays;
    private final TransactionTemplate tx;
    private final Clock clock;

    DealService(DealRepository deals, ContractTermsRepository terms, DeliverableRepository deliverables,
            PaymentRepository payments, CampaignRepository campaigns, BrandProfileRepository brandProfiles,
            CreatorProfileRepository creatorProfiles, BrandProfileService brands, CreatorProfileService creators,
            DealParties parties, FileService files, DealStateMachine machine, AuditLogService audit,
            CampaignCompletion campaignCompletion, MessageService messages, DealDisputeRepository disputes,
            @Value("${wasla.payments.auto-confirm-days}") int autoConfirmDays, TransactionTemplate tx, Clock clock) {
        this.campaignCompletion = campaignCompletion;
        this.messages = messages;
        this.disputes = disputes;
        this.autoConfirmDays = autoConfirmDays;
        this.parties = parties;
        this.files = files;
        this.deals = deals;
        this.terms = terms;
        this.deliverables = deliverables;
        this.payments = payments;
        this.campaigns = campaigns;
        this.brandProfiles = brandProfiles;
        this.creatorProfiles = creatorProfiles;
        this.brands = brands;
        this.creators = creators;
        this.machine = machine;
        this.audit = audit;
        this.tx = tx;
        this.clock = clock;
    }

    DealListView list(Tab tab) {
        Loaded loaded = tx.execute(s -> load(deals.findAllByOrderByCreatedAtDescIdDesc()));
        Refs refs = refs(loaded);
        List<Deal> all = loaded.deals();
        return new DealListView(
                all.stream().filter(deal -> tab.holds(deal.getState())).map(deal -> summary(deal, loaded, refs)).toList(),
                new DealTabCounts(all.size(), count(all, Tab.NEGOTIATING), count(all, Tab.ACTIVE), count(all, Tab.IN_REVIEW),
                        count(all, Tab.COMPLETED), count(all, Tab.CANCELLED_OR_DISPUTED)));
    }

    DealDetailView get(UUID dealId) {
        return detail(tx.execute(s -> load(List.of(deals.findById(dealId).orElseThrow(DealService::notFound)))));
    }

    /**
     * FR-03, PRD AD2: every deal for the admin. Disputed deals first, the longest waiting first, then
     * the newest. {@code text} is looked for in the campaign's title and the two names.
     */
    List<AdminDealRowView> adminList(DealState state, boolean disputesOnly, String text) {
        Loaded loaded = tx.execute(s -> load(deals.findAllByOrderByCreatedAtDescIdDesc()));
        Refs refs = refs(loaded);
        String wanted = text == null ? "" : text.strip().toLowerCase(Locale.ROOT);
        return loaded.deals().stream()
                .filter(deal -> (state == null || deal.getState() == state)
                        && (!disputesOnly || deal.getState() == DealState.DISPUTED))
                .sorted(Comparator.comparing((Deal deal) -> deal.getState() != DealState.DISPUTED)
                        .thenComparing(deal -> deal.getState() == DealState.DISPUTED && deal.getDisputeRaisedAt() != null
                                ? deal.getDisputeRaisedAt() : Instant.MAX))
                .map(deal -> summary(deal, loaded, refs))
                .filter(row -> wanted.isEmpty() || Stream.of(row.campaign().title(),
                                row.brand() == null ? null : row.brand().name(),
                                row.creator() == null ? null : row.creator().displayName())
                        .anyMatch(name -> name != null && name.toLowerCase(Locale.ROOT).contains(wanted)))
                .map(row -> new AdminDealRowView(row.deal(), row.campaign(), row.brand(), row.creator(),
                        row.deliverablesApproved(), row.deliverablesTotal(), row.nextStep(), row.unreadMessages(),
                        row.deal().state() != DealState.DISPUTED || row.deal().dispute() == null ? null
                                : ChronoUnit.DAYS.between(
                                        LocalDate.ofInstant(row.deal().dispute().raisedAt(), CampaignRules.BAGHDAD),
                                        loaded.today())))
                .toList();
    }

    /** The disputed deals, the longest waiting first, for the admin's overview. */
    List<DealSummaryView> disputesWaiting() {
        return adminList(DealState.DISPUTED, true, null).stream()
                .map(row -> new DealSummaryView(row.deal(), row.campaign(), row.brand(), row.creator(),
                        row.deliverablesApproved(), row.deliverablesTotal(), row.nextStep(), row.unreadMessages()))
                .toList();
    }

    /** Newest first, each with what changed from the version before it. */
    List<TermsView> versions(UUID dealId) {
        return tx.execute(s -> {
            deals.findById(dealId).orElseThrow(DealService::notFound);
            List<ContractTerms> newestFirst = terms.findByDealIdOrderByVersionDesc(dealId);
            return IntStream.range(0, newestFirst.size())
                    .mapToObj(i -> TermsView.of(newestFirst.get(i), i + 1 < newestFirst.size() ? newestFirst.get(i + 1) : null))
                    .toList();
        });
    }

    /** FR-18: a new version, accepted by its editor; the other side has to accept again. */
    TermsView editTerms(UUID dealId, TermsRequest request) {
        UUID userId = CurrentUser.id();
        return tx.execute(s -> {
            Deal deal = deals.findByIdForUpdate(dealId).orElseThrow(DealService::notFound);
            Party party = partyOf(deal, userId);
            if (deal.getState() != DealState.NEGOTIATING) {
                throw invalidState("The terms of a deal that is " + deal.getState().json() + " cannot be edited");
            }
            TermsContent content = TermsRules.check(request, CampaignRules.today(clock));
            ContractTerms previous = terms.findByDealIdAndVersion(dealId, deal.getCurrentVersion()).orElseThrow();
            ContractTerms edited = terms.saveAndFlush(ContractTerms.edit(dealId, previous.getVersion() + 1, content, party,
                    userId, clock.instant()));
            deal.newVersion(edited.getVersion());
            deals.saveAndFlush(deal);
            audit.record("contract_terms", edited.getId(), "edited", null, "DRAFT");
            return TermsView.of(edited, previous);
        });
    }

    /** FR-19: when both sides have accepted the newest version it locks and the deal starts. */
    DealDetailView acceptTerms(UUID dealId, int version) {
        UUID userId = CurrentUser.id();
        return detail(tx.execute(s -> {
            Deal deal = deals.findByIdForUpdate(dealId).orElseThrow(DealService::notFound);
            Party party = partyOf(deal, userId);
            if (deal.getState() != DealState.NEGOTIATING) {
                throw invalidState("The terms of a deal that is " + deal.getState().json() + " cannot be accepted");
            }
            if (version != deal.getCurrentVersion()) {
                throw new ApiException(HttpStatus.CONFLICT, "stale_version",
                        "The terms have changed: version " + deal.getCurrentVersion() + " is the newest");
            }
            ContractTerms current = terms.findByDealIdAndVersion(dealId, version).orElseThrow();
            if (!current.acceptedBy(party)) {
                Instant now = clock.instant();
                current.accept(party, now);
                terms.saveAndFlush(current);
                audit.record("contract_terms", current.getId(), "accepted", "DRAFT", current.isLocked() ? "LOCKED" : "DRAFT");
                if (current.isLocked()) {
                    machine.move(deal, DealState.ACTIVE, "started");
                    deals.saveAndFlush(deal);
                }
            }
            return load(List.of(deal));
        }));
    }

    /** PRD D7: either side walks away while the terms are still open. FR-09: that may end the deal's campaign. */
    DealDetailView cancel(UUID dealId) {
        UUID userId = CurrentUser.id();
        Loaded loaded = tx.execute(s -> {
            Deal deal = deals.findByIdForUpdate(dealId).orElseThrow(DealService::notFound);
            partyOf(deal, userId);
            machine.move(deal, DealState.CANCELLED, "cancelled");
            deals.saveAndFlush(deal);
            return load(List.of(deal));
        });
        campaignCompletion.settle(loaded.deals().get(0).getCampaignId());
        return detail(loaded);
    }

    /** Call inside a transaction, as the viewer. {@code previous} is read for a single deal only: its page shows what changed. */
    private Loaded load(List<Deal> found) {
        List<UUID> ids = found.stream().map(Deal::getId).toList();
        UUID userId = CurrentUser.id();
        List<Deliverable> work = ids.isEmpty() ? List.of() : deliverables.findByDealIdInOrderByDealIdAscPositionAsc(ids);
        List<Payment> instalments = ids.isEmpty() ? List.of() : payments.findByDealIdInOrderByDealIdAscSequenceAsc(ids);
        return new Loaded(found,
                ids.isEmpty() ? Map.of() : terms.findCurrentOf(ids).stream()
                        .collect(Collectors.toMap(ContractTerms::getDealId, Function.identity())),
                found.size() != 1 ? null : terms.findByDealIdAndVersion(ids.get(0), found.get(0).getCurrentVersion() - 1)
                        .orElse(null),
                work.stream().collect(Collectors.groupingBy(Deliverable::getDealId)),
                found.size() != 1 ? Map.of()
                        : files.views(Stream.concat(work.stream().map(Deliverable::getScreenshotFileId),
                                instalments.stream().map(Payment::getReceiptFileId)).filter(Objects::nonNull).toList()),
                instalments.stream().collect(Collectors.groupingBy(Payment::getDealId)),
                messages.unread(ids, userId),
                campaigns.findAllById(found.stream().map(Deal::getCampaignId).collect(Collectors.toSet())).stream()
                        .collect(Collectors.toMap(Campaign::getId, Campaign::getTitle)),
                ids.isEmpty() ? Map.of() : disputes.findNewestOf(ids).stream()
                        .collect(Collectors.toMap(DealDispute::getDealId, Function.identity(), (a, b) -> a)),
                userId, CurrentUser.isAdmin(),
                brandProfiles.findByUserId(userId).map(BrandProfile::getId).orElse(null),
                creatorProfiles.findByUserId(userId).map(CreatorProfile::getId).orElse(null),
                CampaignRules.today(clock));
    }

    /** Call outside a transaction: the logos and photos are read as system. */
    private Refs refs(Loaded loaded) {
        Set<UUID> brandIds = loaded.deals().stream().map(Deal::getBrandProfileId).collect(Collectors.toSet());
        Set<UUID> creatorIds = loaded.deals().stream().map(Deal::getCreatorProfileId).collect(Collectors.toSet());
        return new Refs(brands.refs(brandIds), creators.refs(creatorIds));
    }

    private DealSummaryView summary(Deal deal, Loaded loaded, Refs refs) {
        ContractTerms current = loaded.current().get(deal.getId());
        List<Deliverable> work = loaded.deliverables().getOrDefault(deal.getId(), List.of());
        Party viewer = loaded.party(deal);
        return new DealSummaryView(DealView.of(deal, current.getPrice(), loaded.disputes().get(deal.getId())),
                new CampaignRef(deal.getCampaignId(), loaded.campaignTitles().getOrDefault(deal.getCampaignId(), "")),
                deal.shown(refs.brands().get(deal.getBrandProfileId())),
                deal.shown(refs.creators().get(deal.getCreatorProfileId())),
                (int) work.stream().filter(deliverable -> deliverable.getState() == DeliverableState.APPROVED).count(),
                work.size(),
                NextStep.of(deal, current, work, loaded.payments().getOrDefault(deal.getId(), List.of()),
                        viewer == null ? Party.BRAND : viewer, loaded.today()),
                viewer == null ? 0 : loaded.unread().getOrDefault(deal.getId(), 0));
    }

    private DealDetailView detail(Loaded loaded) {
        Deal deal = loaded.deals().get(0);
        DealSummaryView summary = summary(deal, loaded, refs(loaded));
        ContractTerms current = loaded.current().get(deal.getId());
        List<Payment> instalments = loaded.payments().getOrDefault(deal.getId(), List.of());
        Party viewer = loaded.party(deal);
        boolean open = viewer != null && deal.getState() == DealState.NEGOTIATING;
        int revisionsLeft = Math.max(0, current.getRevisions() - deal.getRevisionsUsed());
        return new DealDetailView(summary.deal(), summary.campaign(), summary.brand(), summary.creator(),
                summary.deliverablesApproved(), summary.deliverablesTotal(), summary.nextStep(),
                summary.unreadMessages(), viewer,
                TermsView.of(current, loaded.previous()),
                loaded.deliverables().getOrDefault(deal.getId(), List.of()).stream()
                        .map(deliverable -> DeliverableView.of(deliverable, deal, viewer, revisionsLeft, loaded.today(),
                                deliverable.getScreenshotFileId() == null ? null
                                        : loaded.files().get(deliverable.getScreenshotFileId())))
                        .toList(),
                instalments.stream()
                        .map(payment -> PaymentView.of(payment, deal, viewer, loaded.today(), autoConfirmDays,
                                payment.getReceiptFileId() == null ? null : loaded.files().get(payment.getReceiptFileId())))
                        .toList(),
                totals(instalments, current.getPrice(), loaded.today()), revisionsLeft,
                new DealPermissions(open, open && !current.acceptedBy(viewer), open,
                        viewer != null && MessageService.open(deal.getState()),
                        viewer != null && deal.getState().canBeDisputed(),
                        viewer != null && deal.getState() == DealState.DISPUTED
                                && loaded.viewerId().equals(deal.getDisputeRaisedBy()),
                        loaded.viewerIsAdmin() && deal.getState() == DealState.DISPUTED));
    }

    static PaymentTotalsView totals(List<Payment> payments, long price, LocalDate today) {
        long owed = 0;
        long markedPaid = 0;
        long confirmed = 0;
        long overdue = 0;
        long overdueMaxDays = 0;
        int owedCount = 0;
        int markedPaidCount = 0;
        int confirmedCount = 0;
        int overdueCount = 0;
        for (Payment payment : payments) {
            if (payment.isClosedByAdmin()) {
                continue;
            }
            if (payment.getState() == PaymentState.CONFIRMED) {
                confirmed += payment.getAmount();
                confirmedCount++;
            } else if (payment.getState() == PaymentState.MARKED_PAID) {
                markedPaid += payment.getAmount();
                markedPaidCount++;
            } else {
                owed += payment.getAmount();
                owedCount++;
                if (payment.isOverdue(today)) {
                    overdue += payment.getAmount();
                    overdueCount++;
                    overdueMaxDays = Math.max(overdueMaxDays, ChronoUnit.DAYS.between(payment.getDueDate(), today));
                }
            }
        }
        return new PaymentTotalsView(price, owed, owedCount, markedPaid, markedPaidCount, confirmed, confirmedCount,
                overdue, overdueCount, overdueMaxDays, owed + markedPaid, owedCount + markedPaidCount);
    }

    /** The side the signed-in user is on. An admin reads the deal and is on neither: FR-03 lets them change nothing. */
    private Party partyOf(Deal deal, UUID userId) {
        return parties.of(deal, userId).orElseThrow(
                () -> new ApiException(HttpStatus.FORBIDDEN, "not_allowed", "Only the deal's brand or creator may change it"));
    }

    private static long count(List<Deal> all, Tab tab) {
        return all.stream().filter(deal -> tab.holds(deal.getState())).count();
    }

    private static ApiException invalidState(String message) {
        return new ApiException(HttpStatus.CONFLICT, "invalid_state", message);
    }

    static ApiException notFound() {
        return new ApiException(HttpStatus.NOT_FOUND, "deal_not_found", "Deal not found");
    }
}
