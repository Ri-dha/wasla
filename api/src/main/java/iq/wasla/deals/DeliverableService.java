package iq.wasla.deals;

import java.time.Clock;
import java.util.List;
import java.util.UUID;
import java.util.function.BiFunction;

import iq.wasla.campaigns.CampaignRules;
import iq.wasla.common.audit.AuditLogService;
import iq.wasla.common.security.CurrentUser;
import iq.wasla.common.web.ApiException;
import iq.wasla.deals.DealViews.DeliverableView;
import iq.wasla.files.FilePurpose;
import iq.wasla.files.FileService;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * PRD D3, D4, FR-20, FR-21: the deal's creator submits a deliverable, its brand approves it or asks
 * for changes within the agreed revisions, and the deal is in review while any deliverable waits
 * for the brand. Row-level security hides a deliverable from anyone outside its deal.
 */
@Service
class DeliverableService {

    static final int MAX_NOTE_LENGTH = 1000;

    private final DeliverableRepository deliverables;
    private final DealRepository deals;
    private final ContractTermsRepository terms;
    private final DealParties parties;
    private final DealStateMachine machine;
    private final FileService files;
    private final AuditLogService audit;
    private final DealCompletion completion;
    private final ApprovedPosts approvedPosts;
    private final TransactionTemplate tx;
    private final Clock clock;

    DeliverableService(DeliverableRepository deliverables, DealRepository deals, ContractTermsRepository terms,
            DealParties parties, DealStateMachine machine, FileService files, AuditLogService audit,
            DealCompletion completion, ApprovedPosts approvedPosts, TransactionTemplate tx, Clock clock) {
        this.completion = completion;
        this.approvedPosts = approvedPosts;
        this.deliverables = deliverables;
        this.deals = deals;
        this.terms = terms;
        this.parties = parties;
        this.machine = machine;
        this.files = files;
        this.audit = audit;
        this.tx = tx;
        this.clock = clock;
    }

    record SubmitRequest(String postUrl, String screenshotFileId) {
    }

    record ChangesRequest(String note) {
    }

    /** FR-20: also replaces a submission the brand has not decided on yet, which uses no revision. */
    DeliverableView submit(UUID deliverableId, SubmitRequest request) {
        UUID userId = CurrentUser.id();
        return act(deliverableId, Party.CREATOR, (deal, deliverable) -> {
            if (deliverable.getState() == DeliverableState.APPROVED) {
                throw invalidState("An approved deliverable cannot be submitted again");
            }
            String postUrl = PostLinks.check(request == null ? null : request.postUrl(), deliverable.getPlatform())
                    .orElseThrow(() -> ApiException.invalidField("postUrl",
                            "Enter the https link of the post on " + deliverable.getPlatform().json()));
            // Inside this transaction the file is read as the creator, who reads only their own.
            String fileId = request.screenshotFileId();
            UUID screenshot = fileId == null || fileId.isBlank() ? null
                    : files.requireOwnedFile(parse(fileId), userId, FilePurpose.DELIVERABLE_SCREENSHOT).getId();
            String from = deliverable.getState().name();
            deliverable.submit(postUrl, screenshot, clock.instant());
            return from;
        }, "submitted");
    }

    /** FR-21: final; an approved deliverable never changes again. FR-22: the last approval may complete the deal. */
    DeliverableView approve(UUID deliverableId) {
        DeliverableView approved = act(deliverableId, Party.BRAND, (deal, deliverable) -> {
            requireSubmitted(deliverable);
            deliverable.approve(clock.instant());
            return DeliverableState.SUBMITTED.name();
        }, "approved");
        // The approval is committed; the post's numbers are read off this thread.
        approvedPosts.approved(deliverableId);
        completion.settle(approved.dealId());
        return approved;
    }

    /** FR-21: each request uses one of the deal's agreed revisions; with none left nothing changes. */
    DeliverableView requestChanges(UUID deliverableId, ChangesRequest request) {
        return act(deliverableId, Party.BRAND, (deal, deliverable) -> {
            requireSubmitted(deliverable);
            String note = request == null || request.note() == null ? "" : request.note().strip();
            if (note.isEmpty() || note.length() > MAX_NOTE_LENGTH) {
                throw ApiException.invalidField("note", "Write what should change, in up to " + MAX_NOTE_LENGTH + " characters");
            }
            if (deal.getRevisionsUsed() >= agreedRevisions(deal)) {
                throw new ApiException(HttpStatus.CONFLICT, "revisions_exhausted", "The agreed revisions are used up");
            }
            deliverable.requestChanges(note);
            deal.useRevision();
            return DeliverableState.SUBMITTED.name();
        }, "changes_requested");
    }

    /**
     * Locks the deal, lets {@code move} change the deliverable (it answers the state it left), then
     * settles the deal's state and writes the audit row.
     */
    private DeliverableView act(UUID deliverableId, Party actor, BiFunction<Deal, Deliverable, String> move, String action) {
        UUID userId = CurrentUser.id();
        return tx.execute(s -> {
            UUID dealId = deliverables.findDealIdById(deliverableId).orElseThrow(DeliverableService::notFound);
            Deal deal = deals.findByIdForUpdate(dealId).orElseThrow(DeliverableService::notFound);
            Deliverable deliverable = deliverables.findById(deliverableId).orElseThrow(DeliverableService::notFound);
            Party party = parties.of(deal, userId).orElse(null);
            if (party != actor) {
                throw new ApiException(HttpStatus.FORBIDDEN, "not_allowed",
                        "Only the deal's " + actor.json() + " may do this");
            }
            if (deal.getState() != DealState.ACTIVE && deal.getState() != DealState.IN_REVIEW) {
                throw invalidState("A deliverable of a deal that is " + deal.getState().json() + " cannot change");
            }
            String from = move.apply(deal, deliverable);
            deliverables.saveAndFlush(deliverable);
            audit.record("deliverable", deliverable.getId(), action, from, deliverable.getState().name());
            settle(deal);
            deals.saveAndFlush(deal);
            UUID screenshot = deliverable.getScreenshotFileId();
            return DeliverableView.of(deliverable, deal, party, agreedRevisions(deal) - deal.getRevisionsUsed(),
                    CampaignRules.today(clock), screenshot == null ? null : files.views(List.of(screenshot)).get(screenshot));
        });
    }

    /** In review while any deliverable waits for the brand, active otherwise. */
    private void settle(Deal deal) {
        boolean waiting = deliverables.findByDealIdInOrderByDealIdAscPositionAsc(List.of(deal.getId())).stream()
                .anyMatch(deliverable -> deliverable.getState() == DeliverableState.SUBMITTED);
        DealState next = waiting ? DealState.IN_REVIEW : DealState.ACTIVE;
        if (deal.getState() != next) {
            machine.move(deal, next, waiting ? "review_started" : "review_finished");
        }
    }

    private int agreedRevisions(Deal deal) {
        return terms.findByDealIdAndVersion(deal.getId(), deal.getCurrentVersion()).orElseThrow().getRevisions();
    }

    private static void requireSubmitted(Deliverable deliverable) {
        if (deliverable.getState() != DeliverableState.SUBMITTED) {
            throw invalidState("A deliverable that is " + deliverable.getState().json() + " cannot be reviewed");
        }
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
        return new ApiException(HttpStatus.NOT_FOUND, "deliverable_not_found", "Deliverable not found");
    }
}
