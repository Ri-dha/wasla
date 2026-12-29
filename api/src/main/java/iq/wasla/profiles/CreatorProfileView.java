package iq.wasla.profiles;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import iq.wasla.files.FileView;
import iq.wasla.stats.SocialAccountViews.SocialAccountView;

/**
 * A creator's profile as the website shows it. {@code accounts}: every account for the creator
 * and admins, only the connected ones for anyone else. {@code verified} (FR-07): at least one
 * connected account synced in the last 7 days.
 */
public record CreatorProfileView(
        CreatorDetails profile,
        List<SocialAccountView> accounts,
        List<CreatorRateCardView> rateCards,
        boolean verified,
        CreatorCompleteness completeness,
        CreatorViewer viewer) {

    public record CreatorDetails(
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

    /**
     * Only for a brand that is looking. {@code invitedCampaignIds}: the brand's open campaigns where
     * this creator is invited or still in the running. {@code unavailableCampaignIds}: its open
     * campaigns that cannot invite this creator, because an invitation or application exists.
     */
    public record CreatorViewer(boolean saved, List<UUID> invitedCampaignIds, List<UUID> unavailableCampaignIds) {
    }
}
