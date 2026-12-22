package iq.wasla.campaigns;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import iq.wasla.profiles.CreatorCampaignLinks;

import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

/** Reads the applications and invitations on a brand's open campaigns for creator cards and pages. */
@Component
class BrandCampaignLinks implements CreatorCampaignLinks {

    private static final Set<String> ENDED = Set.of(ApplicationState.DECLINED.name(), ApplicationState.WITHDRAWN.name(),
            ApplicationState.REJECTED.name());

    private final NamedParameterJdbcTemplate jdbc;

    BrandCampaignLinks(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Map<UUID, Links> ofBrand(UUID brandUserId, Collection<UUID> creatorProfileIds) {
        if (creatorProfileIds.isEmpty()) {
            return Map.of();
        }
        Map<UUID, Links> links = new HashMap<>();
        jdbc.query("""
                select a.creator_profile_id, a.campaign_id, a.state
                from applications a
                join campaigns c on c.id = a.campaign_id
                join brand_profiles b on b.id = c.brand_profile_id
                where b.user_id = :user and c.state = 'OPEN' and a.creator_profile_id in (:creators)
                order by a.applied_at, a.id
                """, Map.of("user", brandUserId, "creators", creatorProfileIds), row -> {
                    Links of = links.computeIfAbsent(row.getObject("creator_profile_id", UUID.class),
                            id -> new Links(new ArrayList<>(), new ArrayList<>()));
                    UUID campaignId = row.getObject("campaign_id", UUID.class);
                    of.unavailableCampaignIds().add(campaignId);
                    if (!ENDED.contains(row.getString("state"))) {
                        of.invitedCampaignIds().add(campaignId);
                    }
                });
        return links;
    }
}
