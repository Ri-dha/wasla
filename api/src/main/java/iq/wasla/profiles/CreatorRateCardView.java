package iq.wasla.profiles;

import java.util.UUID;

/** {@code creatorId} is the creator profile's id; {@code price} is whole IQD. */
public record CreatorRateCardView(UUID id, UUID creatorId, Platform platform, DeliverableFormat format, long price,
        int quantity) {
}
