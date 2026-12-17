package iq.wasla.profiles;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import iq.wasla.files.FileView;

/** A creator's profile as the website shows it. Connected accounts and stats come with THE-24. */
public record CreatorProfileView(
        Profile profile,
        List<Object> accounts,
        List<CreatorRateCardView> rateCards,
        boolean verified,
        CreatorCompleteness completeness,
        Viewer viewer) {

    public record Profile(
            UUID id,
            UUID userId,
            String displayName,
            String personName,
            FileView photo,
            String bio,
            List<String> nicheIds,
            String country,
            String cityId,
            List<String> languageIds,
            String publicHandle,
            boolean publicProfileEnabled,
            Instant createdAt) {
    }

    /** Only for a brand that is looking; saved creators and invitations come with THE-16 and THE-17. */
    public record Viewer(boolean saved, List<UUID> invitedCampaignIds, List<UUID> unavailableCampaignIds) {

        static final Viewer NOTHING_YET = new Viewer(false, List.of(), List.of());
    }
}
