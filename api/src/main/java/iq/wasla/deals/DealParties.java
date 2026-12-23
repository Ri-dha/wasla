package iq.wasla.deals;

import java.util.Optional;
import java.util.UUID;

import iq.wasla.profiles.BrandProfileRepository;
import iq.wasla.profiles.CreatorProfileRepository;

import org.springframework.stereotype.Component;

/** Which side of a deal a user is on. An admin is on neither. Call inside a transaction. */
@Component
class DealParties {

    private final BrandProfileRepository brandProfiles;
    private final CreatorProfileRepository creatorProfiles;

    DealParties(BrandProfileRepository brandProfiles, CreatorProfileRepository creatorProfiles) {
        this.brandProfiles = brandProfiles;
        this.creatorProfiles = creatorProfiles;
    }

    Optional<Party> of(Deal deal, UUID userId) {
        if (brandProfiles.findByUserId(userId).filter(profile -> profile.getId().equals(deal.getBrandProfileId())).isPresent()) {
            return Optional.of(Party.BRAND);
        }
        if (creatorProfiles.findByUserId(userId).filter(profile -> profile.getId().equals(deal.getCreatorProfileId())).isPresent()) {
            return Optional.of(Party.CREATOR);
        }
        return Optional.empty();
    }
}
