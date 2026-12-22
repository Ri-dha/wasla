package iq.wasla.profiles;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * What ties creators to the open campaigns of the brand that is looking at them. The campaigns
 * module implements it, so profiles need not know about applications.
 */
public interface CreatorCampaignLinks {

    /** By creator profile id; a creator with no tie is absent. Call inside a transaction, as the brand's user. */
    Map<UUID, Links> ofBrand(UUID brandUserId, Collection<UUID> creatorProfileIds);

    /**
     * {@code invitedCampaignIds}: open campaigns where the creator is invited or still in the running.
     * {@code unavailableCampaignIds}: open campaigns where any invitation or application exists.
     */
    record Links(List<UUID> invitedCampaignIds, List<UUID> unavailableCampaignIds) {

        static final Links NONE = new Links(List.of(), List.of());
    }
}
