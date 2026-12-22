package iq.wasla.campaigns;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import iq.wasla.profiles.BrandRefView;
import iq.wasla.profiles.DeliverableFormat;
import iq.wasla.profiles.Platform;

/**
 * The creator's applications, newest first. {@code invitations} holds the invited ones; {@code rows} and {@code counts} leave out invited and declined. "waiting" is applied.
 */
public record MyApplicationsView(List<MyApplicationRow> invitations, List<MyApplicationRow> rows, Counts counts) {

    /** {@code dealState} is the state of the deal an accepted application led to, else null. */
    public record MyApplicationRow(ApplicationView application, CampaignSummary campaign, BrandRefView brand,
            String dealState) {
    }

    public record CampaignSummary(UUID id, String title, List<Platform> platforms, List<DeliverableFormat> deliverableTypes,
            Long budgetMin, Long budgetMax, LocalDate applicationDeadline, CampaignState state) {

        static CampaignSummary of(CampaignView campaign) {
            return new CampaignSummary(campaign.id(), campaign.title(), campaign.platforms(), campaign.deliverableTypes(),
                    campaign.budgetMin(), campaign.budgetMax(), campaign.applicationDeadline(), campaign.state());
        }
    }

    public record Counts(long all, long waiting, long shortlisted, long accepted, long rejected, long withdrawn) {
    }
}
