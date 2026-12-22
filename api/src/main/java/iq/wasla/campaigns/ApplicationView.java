package iq.wasla.campaigns;

import java.time.Instant;
import java.util.UUID;

/**
 * {@code creatorId} is the creator profile's id; {@code createdAt} is when the application was last
 * sent; {@code proposedPrice} is whole IQD. {@code dealId} is the deal an accepted application led to.
 */
public record ApplicationView(UUID id, UUID campaignId, UUID creatorId, ApplicationState state,
        ApplicationOrigin origin, String pitch, Long proposedPrice, Instant createdAt, Instant decidedAt,
        boolean seenByBrand, UUID dealId) {

    static ApplicationView of(Application application) {
        return new ApplicationView(application.getId(), application.getCampaignId(), application.getCreatorProfileId(),
                application.getState(), application.getOrigin(), application.getPitch(), application.getProposedPrice(),
                application.getAppliedAt(), application.getDecidedAt(), application.isSeenByBrand(), application.getDealId());
    }

    ApplicationView withDeal(UUID newDealId) {
        return new ApplicationView(id, campaignId, creatorId, state, origin, pitch, proposedPrice, createdAt, decidedAt,
                seenByBrand, newDealId);
    }
}
