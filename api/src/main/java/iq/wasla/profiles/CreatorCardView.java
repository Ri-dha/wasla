package iq.wasla.profiles;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import iq.wasla.files.FileView;
import iq.wasla.stats.SocialAccountViews.CardAccountView;

/**
 * A creator as an applicant row shows them. {@code publicHandle} is null when the public page is
 * off. {@code verified} (FR-07): a connected account synced in the last 7 days. {@code accounts}:
 * the connected accounts that have numbers, most followers first; {@code primary}: the first of
 * them, or the one on the platform the list was filtered by; null when there is none.
 * {@code startingRate} is the creator's lowest rate. {@code saved} and
 * {@code invitedCampaignIds} (the viewing brand's open campaigns the creator is invited to or in the
 * running for) are filled for a brand.
 */
public record CreatorCardView(UUID id, String displayName, String publicHandle, FileView photo, List<String> nicheIds,
        String cityId, String country, List<String> languageIds, boolean verified, List<CardAccountView> accounts,
        CardAccountView primary,
        StartingRate startingRate, boolean saved, List<UUID> invitedCampaignIds, Instant joinedAt) {

    public record StartingRate(Platform platform, DeliverableFormat format, long price) {
    }
}
