package iq.wasla.deals;

import java.time.LocalDate;

import iq.wasla.profiles.DeliverableFormat;
import iq.wasla.profiles.Platform;

/** One piece of content the terms ask for; stored inside contract_terms.deliverables. */
public record TermsDeliverable(String title, DeliverableFormat type, Platform platform, LocalDate dueDate) {
}
