package iq.wasla.campaigns;

import java.util.List;

import iq.wasla.profiles.CreatorCardView;

/** One page of a campaign's applicants for its brand, with the campaign's counts for the tabs. */
public record ApplicantListView(List<ApplicantRowView> items, long total, int page, int pageSize, int pageCount,
        CampaignCountsView counts) {

    /** {@code creator} is null when the creator's account is no longer active and approved: they cannot be accepted. */
    public record ApplicantRowView(ApplicationView application, CreatorCardView creator) {
    }
}
