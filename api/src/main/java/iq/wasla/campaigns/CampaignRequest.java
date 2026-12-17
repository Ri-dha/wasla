package iq.wasla.campaigns;

import java.math.BigDecimal;
import java.util.List;

import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Schema;

/** PRD C1. Budgets are whole IQD per creator; dates are {@code YYYY-MM-DD}. Only the title is needed for a draft. */
public record CampaignRequest(
        String title,
        String summary,
        String brief,
        List<String> requirements,
        @ArraySchema(schema = @Schema(allowableValues = {"instagram", "tiktok", "youtube"})) List<String> platforms,
        @ArraySchema(schema = @Schema(allowableValues = {"post", "reel", "story", "video"})) List<String> deliverableTypes,
        BigDecimal budgetMin,
        BigDecimal budgetMax,
        List<String> nicheIds,
        String targetCountry,
        BigDecimal followerMin,
        @Schema(format = "date") String applicationDeadline,
        @Schema(format = "date") String contentDueDate) {
}
