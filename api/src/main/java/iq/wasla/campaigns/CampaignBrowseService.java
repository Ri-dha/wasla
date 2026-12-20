package iq.wasla.campaigns;

import java.time.Clock;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import iq.wasla.campaigns.CampaignListingView.CampaignPage;
import iq.wasla.campaigns.CampaignListingView.MyApplicationRef;
import iq.wasla.common.security.CurrentUser;
import iq.wasla.profiles.BrandRefView;
import iq.wasla.profiles.BrandProfileService;
import iq.wasla.profiles.CreatorProfile;
import iq.wasla.profiles.CreatorProfileRepository;
import iq.wasla.profiles.Platform;

import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/** PRD C3, FR-10: open campaigns for a creator, filtered, sorted and paged. */
@Service
class CampaignBrowseService {

    static final int DEFAULT_PAGE_SIZE = 6;
    static final int MAX_PAGE_SIZE = 50;

    /** A campaign falls in the band of its highest budget, as on the website. */
    enum BudgetBand {
        UP_TO_500K("c.budget_max <= 500000"),
        FROM_500K_TO_1M("c.budget_max > 500000 and c.budget_max <= 1000000"),
        OVER_1M("c.budget_max > 1000000");

        private final String sql;

        BudgetBand(String sql) {
            this.sql = sql;
        }
    }

    enum Sort {
        CLOSING_SOON("c.application_deadline, c.published_at desc, c.id"),
        NEWEST("c.published_at desc, c.id"),
        HIGHEST_BUDGET("c.budget_max desc, c.application_deadline, c.id");

        private final String sql;

        Sort(String sql) {
            this.sql = sql;
        }
    }

    record Query(String text, Platform platform, String nicheId, BudgetBand budget, String country, Sort sort,
            int page, int pageSize) {
    }

    private record Found(List<CampaignView> campaigns, Map<UUID, Application> mine, long total, int page, int pageSize,
            LocalDate today) {
    }

    private final CampaignRepository campaigns;
    private final ApplicationRepository applications;
    private final CreatorProfileRepository creators;
    private final BrandProfileService brands;
    private final NamedParameterJdbcTemplate jdbc;
    private final TransactionTemplate tx;
    private final Clock clock;

    CampaignBrowseService(CampaignRepository campaigns, ApplicationRepository applications,
            CreatorProfileRepository creators, BrandProfileService brands, NamedParameterJdbcTemplate jdbc,
            TransactionTemplate tx, Clock clock) {
        this.campaigns = campaigns;
        this.applications = applications;
        this.creators = creators;
        this.brands = brands;
        this.jdbc = jdbc;
        this.tx = tx;
        this.clock = clock;
    }

    CampaignPage browse(Query query) {
        UUID userId = CurrentUser.id();
        Found found = tx.execute(s -> find(query, userId));
        Map<UUID, BrandRefView> brandRefs = brands.refs(
                found.campaigns().stream().map(CampaignView::brandId).collect(Collectors.toSet()));
        List<CampaignListingView> items = found.campaigns().stream()
                .map(campaign -> new CampaignListingView(campaign, brandRefs.get(campaign.brandId()),
                        MyApplicationRef.of(found.mine().get(campaign.id())), ApplicationService.ELIGIBLE,
                        closesInDays(campaign.applicationDeadline(), found.today())))
                .toList();
        int pageCount = (int) Math.max(1, (found.total() + found.pageSize() - 1) / found.pageSize());
        return new CampaignPage(items, found.total(), found.page(), found.pageSize(), pageCount);
    }

    static Integer closesInDays(LocalDate deadline, LocalDate today) {
        return deadline == null ? null : (int) ChronoUnit.DAYS.between(today, deadline);
    }

    private Found find(Query query, UUID userId) {
        LocalDate today = CampaignRules.today(clock);
        Map<String, Object> params = new HashMap<>();
        params.put("today", today);
        // A creator with an application reads the campaign whatever its brand's standing, so the brand is checked here.
        StringBuilder where = new StringBuilder(" from campaigns c where c.state = 'OPEN'"
                + " and c.application_deadline >= :today and app.is_visible_brand(c.brand_profile_id)");
        if (query.text() != null && !query.text().isBlank()) {
            where.append(" and (c.title ilike :text escape '!' or c.summary ilike :text escape '!'"
                    + " or c.brief ilike :text escape '!')");
            params.put("text", "%" + escapeLike(query.text().strip()) + "%");
        }
        if (query.platform() != null) {
            where.append(" and exists (select 1 from campaign_platforms p where p.campaign_id = c.id and p.platform = :platform)");
            params.put("platform", query.platform().name());
        }
        if (query.nicheId() != null && !query.nicheId().isBlank()) {
            where.append(" and exists (select 1 from campaign_niches n where n.campaign_id = c.id and n.niche_id = :niche)");
            params.put("niche", query.nicheId().strip());
        }
        if (query.budget() != null) {
            where.append(" and ").append(query.budget().sql);
        }
        if (query.country() != null && !query.country().isBlank()) {
            where.append(" and c.target_country = :country");
            params.put("country", query.country().strip());
        }

        int size = query.pageSize() < 1 ? DEFAULT_PAGE_SIZE : Math.min(query.pageSize(), MAX_PAGE_SIZE);
        long total = Objects.requireNonNull(jdbc.queryForObject("select count(*)" + where, params, Long.class));
        int pageCount = (int) Math.max(1, (total + size - 1) / size);
        int page = Math.min(Math.max(query.page(), 1), pageCount);
        params.put("limit", size);
        params.put("offset", (page - 1) * size);
        List<UUID> ids = jdbc.queryForList("select c.id" + where + " order by " + query.sort().sql
                + " limit :limit offset :offset", params, UUID.class);

        Map<UUID, Campaign> byId = campaigns.findAllById(ids).stream()
                .collect(Collectors.toMap(Campaign::getId, Function.identity()));
        List<CampaignView> page0 = ids.stream().map(byId::get).filter(Objects::nonNull).map(CampaignView::of).toList();
        Map<UUID, Application> mine = creators.findByUserId(userId).map(CreatorProfile::getId)
                .map(profileId -> applications.findByCreatorProfileIdAndCampaignIdIn(profileId, ids))
                .orElse(List.of()).stream()
                .collect(Collectors.toMap(Application::getCampaignId, Function.identity()));
        return new Found(page0, mine, total, page, size, today);
    }

    static String escapeLike(String text) {
        return text.replace("!", "!!").replace("%", "!%").replace("_", "!_");
    }
}
