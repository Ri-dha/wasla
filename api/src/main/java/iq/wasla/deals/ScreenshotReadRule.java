package iq.wasla.deals;

import java.util.UUID;

import iq.wasla.files.FilePurpose;
import iq.wasla.files.FileReadRule;
import iq.wasla.files.StoredFile;

import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/** FR-03: both parties of a deal read the screenshot one of its deliverables holds now. */
@Component
class ScreenshotReadRule implements FileReadRule {

    private final DeliverableRepository deliverables;
    private final DealRepository deals;
    private final DealParties parties;
    private final TransactionTemplate tx;

    ScreenshotReadRule(DeliverableRepository deliverables, DealRepository deals, DealParties parties, TransactionTemplate tx) {
        this.deliverables = deliverables;
        this.deals = deals;
        this.parties = parties;
        this.tx = tx;
    }

    @Override
    public boolean mayRead(StoredFile file, UUID userId) {
        if (file.getPurpose() != FilePurpose.DELIVERABLE_SCREENSHOT) {
            return false;
        }
        return Boolean.TRUE.equals(tx.execute(s -> deliverables.findByScreenshotFileId(file.getId())
                .flatMap(deliverable -> deals.findById(deliverable.getDealId()))
                .flatMap(deal -> parties.of(deal, userId))
                .isPresent()));
    }
}
