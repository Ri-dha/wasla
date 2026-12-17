package iq.wasla.profiles;

import java.util.UUID;

/** {@code creatorId} is the creator profile's id; {@code price} is whole IQD. */
public record CreatorRateCardView(UUID id, UUID creatorId, Platform platform, DeliverableFormat format, long price,
        int quantity) {

    static CreatorRateCardView of(CreatorRateCard rate) {
        return new CreatorRateCardView(rate.getId(), rate.getCreatorProfileId(), rate.getPlatform(), rate.getFormat(),
                rate.getPrice(), rate.getQuantity());
    }
}
