package iq.wasla.campaigns;

import java.math.BigDecimal;

/** PRD C4: a pitch of up to 1,000 characters and a price in whole IQD. */
public record ApplyRequest(String pitch, BigDecimal proposedPrice) {
}
