package iq.wasla.campaigns;

import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import iq.wasla.campaigns.BrandCampaignListView.BrandCampaignRowView;
import iq.wasla.profiles.BrandRefView;

import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

/** The campaigns a dashboard shows (THE-38 N-06, N-07). Every method runs inside the caller's transaction. */
@Component
public class CampaignDashboardReads {

    private final CampaignRepository campaigns;
    private final ApplicationReviewService reviews;
    private final NamedParameterJdbcTemplate jdbc;

    CampaignDashboardReads(CampaignRepository campaigns, ApplicationReviewService reviews, NamedParameterJdbcTemplate jdbc) {
        this.campaigns = campaigns;
        this.reviews = reviews;
        this.jdbc = jdbc;
    }

    /** The brand's campaigns that are not drafts, newest published first, with their counts. */
    public List<BrandCampaignRowView> newestOfBrand(UUID brandProfileId, int limit) {
        List<Campaign> shown = campaigns.findByBrandProfileIdOrderByCreatedAtDescIdDesc(brandProfileId).stream()
                .filter(campaign -> campaign.getState() != CampaignState.DRAFT)
                .sorted(Comparator.comparing(Campaign::getPublishedAt).reversed())
                .limit(limit).toList();
        Map<UUID, CampaignCountsView> counts = reviews.counts(shown.stream().map(Campaign::getId).toList());
        return shown.stream()
                .map(campaign -> new BrandCampaignRowView(CampaignView.of(campaign),
                        counts.getOrDefault(campaign.getId(), CampaignCountsView.NONE_YET)))
                .toList();
    }

    /**
     * Open campaigns of visible brands in one of the creator's niches that the creator has neither
     * applied to nor been invited to, newest first.
     */
    public List<CampaignView> suggestedFor(UUID creatorProfileId, LocalDate today, int limit) {
        List<UUID> ids = jdbc.queryForList("""
                select c.id from campaigns c
                where c.state = 'OPEN' and c.application_deadline >= :today and app.is_visible_brand(c.brand_profile_id)
                  and exists (select 1 from campaign_niches n
                              join creator_profile_niches mine on mine.niche_id = n.niche_id
                              where n.campaign_id = c.id and mine.creator_profile_id = :creator)
                  and not exists (select 1 from applications a
                                  where a.campaign_id = c.id and a.creator_profile_id = :creator)
                order by c.published_at desc, c.id limit :limit
                """, Map.of("today", today, "creator", creatorProfileId, "limit", limit), UUID.class);
        Map<UUID, Campaign> byId = campaigns.findAllById(ids).stream()
                .collect(Collectors.toMap(Campaign::getId, Function.identity()));
        return ids.stream().map(byId::get).filter(Objects::nonNull).map(CampaignView::of).toList();
    }

    /** A campaign the creator has no application on, as the browse list shows it. */
    public static CampaignListingView listing(CampaignView campaign, BrandRefView brand, LocalDate today) {
        return new CampaignListingView(campaign, brand, null, ApplicationService.ELIGIBLE,
                CampaignBrowseService.closesInDays(campaign.applicationDeadline(), today));
    }
}
