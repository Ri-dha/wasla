package iq.wasla.campaigns;

import java.math.BigDecimal;

/** PRD C6: the creator's price in whole IQD; left out, the campaign's lower budget is taken. */
public record AcceptInvitationRequest(BigDecimal proposedPrice) {
}
