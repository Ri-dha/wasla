package iq.wasla.profiles;

import java.math.BigDecimal;

import io.swagger.v3.oas.annotations.media.Schema;

/** {@code price} is whole IQD; {@code quantity} is how many pieces it covers (1 when left out). */
public record CreatorRateCardRequest(
        @Schema(allowableValues = {"instagram", "tiktok", "youtube"}) String platform,
        @Schema(allowableValues = {"post", "reel", "story", "video"}) String format,
        BigDecimal price,
        Integer quantity) {
}
