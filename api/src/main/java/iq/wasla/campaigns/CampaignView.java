package iq.wasla.campaigns;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import iq.wasla.profiles.DeliverableFormat;
import iq.wasla.profiles.Platform;

/**
 * {@code brandId} is the brand profile's id. Text a draft has not filled in is an empty string.
 * {@code closingNote} is what an admin who closed the campaign wrote to its brand; null otherwise.
 */
public record CampaignView(
        UUID id,
        UUID brandId,
        String title,
        String summary,
        String brief,
        List<String> requirements,
        List<Platform> platforms,
        List<DeliverableFormat> deliverableTypes,
        Long budgetMin,
        Long budgetMax,
        List<String> nicheIds,
        String targetCountry,
        long followerMin,
        LocalDate applicationDeadline,
        LocalDate contentDueDate,
        CampaignState state,
        Instant createdAt,
        Instant publishedAt,
        Instant closedAt,
        String closingNote) {

    /** Reads the campaign's lists, so call it inside the transaction that loaded it. */
    static CampaignView of(Campaign campaign) {
        return new CampaignView(campaign.getId(), campaign.getBrandProfileId(), campaign.getTitle(),
                orEmpty(campaign.getSummary()), orEmpty(campaign.getBrief()), campaign.getRequirements(),
                campaign.getPlatforms().stream().sorted().toList(),
                campaign.getDeliverableTypes().stream().sorted().toList(),
                campaign.getBudgetMin(), campaign.getBudgetMax(), campaign.getNicheIds(), campaign.getTargetCountry(),
                campaign.getFollowerMin(), campaign.getApplicationDeadline(), campaign.getContentDueDate(),
                campaign.getState(), campaign.getCreatedAt(), campaign.getPublishedAt(), campaign.getClosedAt(),
                campaign.getClosingNote());
    }

    private static String orEmpty(String value) {
        return value == null ? "" : value;
    }
}
