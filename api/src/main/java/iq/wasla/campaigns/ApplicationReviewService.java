package iq.wasla.campaigns;

import java.time.Clock;
import java.time.Duration;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import iq.wasla.accounts.AccountGate;
import iq.wasla.campaigns.ApplicantListView.ApplicantRowView;
import iq.wasla.common.audit.AuditLogService;
import iq.wasla.common.ratelimit.RateLimiter;
import iq.wasla.common.security.CurrentUser;
import iq.wasla.common.web.ApiException;
import iq.wasla.profiles.BrandProfile;
import iq.wasla.profiles.BrandProfileRepository;
import iq.wasla.profiles.CreatorCardView;
import iq.wasla.profiles.CreatorProfileRepository;
import iq.wasla.profiles.CreatorProfileService;
import iq.wasla.profiles.Platform;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/** PRD C5, C6, FR-03, FR-13, FR-14: a brand reads the applicants on its campaign, shortlists, accepts or rejects them, and invites creators. */
@Service
class ApplicationReviewService {

    static final int DEFAULT_PAGE_SIZE = 5;
    static final int MAX_PAGE_SIZE = 50;

    /** A withdrawn application is in no tab: the brand never sees it. */
    enum Tab {
        APPLICANTS(ApplicationState.APPLIED, ApplicationState.SHORTLISTED, ApplicationState.ACCEPTED),
        SHORTLIST(ApplicationState.SHORTLISTED),
        INVITED(ApplicationState.INVITED),
        REJECTED(ApplicationState.REJECTED);

        private final List<String> states;

        Tab(ApplicationState... states) {
            this.states = List.of(states).stream().map(Enum::name).toList();
        }
    }

    /** {@code %1$s} and {@code %2$s}: the follower and engagement numbers the row is ranked by. */
    enum Sort {
        NEWEST("a.applied_at desc, a.id"),
        PRICE("a.proposed_price nulls last, a.applied_at desc, a.id"),
        FOLLOWERS("coalesce(%1$s, 0) desc, a.applied_at desc, a.id"),
        ENGAGEMENT("coalesce(%2$s, 0) desc, a.applied_at desc, a.id");

        private final String sql;

        Sort(String sql) {
            this.sql = sql;
        }
    }

    /** {@code platform}: only applicants with a connected account there, ranked by that account's numbers. */
    record Query(Tab tab, String text, Platform platform, Sort sort, int page, int pageSize) {
    }

    private record Found(List<ApplicationView> applications, long total, int page, int pageSize, CampaignCountsView counts) {
    }

    private final ApplicationRepository applications;
    private final CampaignRepository campaigns;
    private final BrandProfileRepository brandProfiles;
    private final CreatorProfileRepository creatorProfiles;
    private final CreatorProfileService creators;
    private final AccountGate gate;
    private final DealOpener deals;
    private final AuditLogService audit;
    private final RateLimiter rateLimiter;
    private final int invitationsPerDay;
    private final NamedParameterJdbcTemplate jdbc;
    private final TransactionTemplate tx;
    private final Clock clock;

    ApplicationReviewService(ApplicationRepository applications, CampaignRepository campaigns,
            BrandProfileRepository brandProfiles, CreatorProfileRepository creatorProfiles, CreatorProfileService creators,
            AccountGate gate, DealOpener deals, AuditLogService audit, RateLimiter rateLimiter,
            @Value("${wasla.invitations.per-day}") int invitationsPerDay, NamedParameterJdbcTemplate jdbc,
            TransactionTemplate tx, Clock clock) {
        this.applications = applications;
        this.campaigns = campaigns;
        this.brandProfiles = brandProfiles;
        this.creatorProfiles = creatorProfiles;
        this.creators = creators;
        this.gate = gate;
        this.deals = deals;
        this.audit = audit;
        this.rateLimiter = rateLimiter;
        this.invitationsPerDay = invitationsPerDay;
        this.jdbc = jdbc;
        this.tx = tx;
        this.clock = clock;
    }

    ApplicantListView list(UUID campaignId, Query query) {
        UUID userId = CurrentUser.id();
        Found found = tx.execute(s -> find(campaignId, query, userId));
        Map<UUID, CreatorCardView> cards = creators.cards(
                found.applications().stream().map(ApplicationView::creatorId).collect(Collectors.toSet()), query.platform());
        List<ApplicantRowView> items = found.applications().stream()
                .map(application -> new ApplicantRowView(application, cards.get(application.creatorId())))
                .toList();
        int pageCount = (int) Math.max(1, (found.total() + found.pageSize() - 1) / found.pageSize());
        return new ApplicantListView(items, found.total(), found.page(), found.pageSize(), pageCount, found.counts());
    }

    ApplicationView shortlist(UUID applicationId) {
        return move(applicationId, ApplicationState.SHORTLISTED, "shortlisted");
    }

    ApplicationView unshortlist(UUID applicationId) {
        return move(applicationId, ApplicationState.APPLIED, "unshortlisted");
    }

    /** FR-17: the decision and the deal it opens, in one transaction. */
    ApplicationView accept(UUID applicationId) {
        return move(applicationId, ApplicationState.ACCEPTED, "accepted");
    }

    ApplicationView reject(UUID applicationId) {
        return move(applicationId, ApplicationState.REJECTED, "rejected");
    }

    /**
     * FR-14: the brand invites a creator it can see to its own open campaign, once. Only an
     * invitation that is sent counts toward the day's limit.
     */
    ApplicationView invite(UUID campaignId, InviteRequest request) {
        UUID userId = CurrentUser.id();
        UUID creatorId = CreatorProfileService.parseId(request == null || request.creatorId() == null ? "" : request.creatorId())
                .orElseThrow(() -> ApiException.invalidField("creatorId", "Choose a creator"));
        try {
            return tx.execute(s -> {
                gate.requireVerifiedAndApproved(userId);
                Campaign campaign = myCampaign(campaignId, userId).orElseThrow(CampaignService::notFound);
                if (campaign.getState() != CampaignState.OPEN) {
                    throw invalidState("Creators are invited while the campaign is open");
                }
                if (!creatorProfiles.existsById(creatorId)) {
                    throw CreatorProfileService.notFound();
                }
                if (applications.findOnCampaignForUpdate(campaignId, creatorId).isPresent()) {
                    throw alreadyThere();
                }
                if (!rateLimiter.tryAcquire("invite:" + userId, invitationsPerDay, Duration.ofDays(1))) {
                    throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "invitation_limit",
                            "You can send " + invitationsPerDay + " invitations a day; try again tomorrow");
                }
                Application invitation = Application.invitation(campaignId, creatorId, clock.instant());
                applications.saveAndFlush(invitation);
                audit.record("application", invitation.getId(), "invited", null, ApplicationState.INVITED.name());
                return ApplicationView.of(invitation);
            });
        } catch (DataIntegrityViolationException e) {
            // Two requests at once: the second meets the one-row-per-campaign-and-creator key.
            throw alreadyThere();
        }
    }

    /** Counts per campaign for the caller, who reads only the applications row-level security allows. Call inside a transaction. */
    Map<UUID, CampaignCountsView> counts(Collection<UUID> campaignIds) {
        if (campaignIds.isEmpty()) {
            return Map.of();
        }
        Map<UUID, CampaignCountsView> counts = new HashMap<>();
        jdbc.query("""
                select a.campaign_id,
                       count(*) filter (where a.state in ('APPLIED', 'SHORTLISTED', 'ACCEPTED')) as applicants,
                       count(*) filter (where a.state in ('APPLIED', 'SHORTLISTED') and not a.seen_by_brand) as new_applicants,
                       count(*) filter (where a.state in ('APPLIED', 'SHORTLISTED') and not a.seen_by_brand and p.verified) as new_verified,
                       count(*) filter (where a.state = 'SHORTLISTED') as shortlisted,
                       count(*) filter (where a.state = 'INVITED') as invited,
                       count(*) filter (where a.state = 'REJECTED') as rejected,
                       count(d.id) as deals,
                       count(d.id) filter (where d.state in ('NEGOTIATING', 'ACTIVE', 'IN_REVIEW')) as deals_in_progress
                from applications a left join deals d on d.application_id = a.id
                left join creator_profiles p on p.id = a.creator_profile_id
                where a.campaign_id in (:ids) group by a.campaign_id
                """, Map.of("ids", campaignIds), row -> {
                    counts.put(row.getObject("campaign_id", UUID.class), new CampaignCountsView(row.getLong("applicants"),
                            row.getLong("new_applicants"), row.getLong("new_verified"), row.getLong("shortlisted"), row.getLong("invited"),
                            row.getLong("rejected"), row.getLong("deals"), row.getLong("deals_in_progress")));
                });
        return counts;
    }

    private Found find(UUID campaignId, Query query, UUID userId) {
        myCampaign(campaignId, userId).orElseThrow(CampaignService::notFound);
        Map<String, Object> params = new HashMap<>();
        params.put("campaign", campaignId);
        params.put("states", query.tab().states);
        // Row-level security hides the profile of a creator who is no longer active and approved,
        // so such a row has no name here and a name search leaves it out.
        StringBuilder where = new StringBuilder(" from applications a"
                + " left join creator_profiles p on p.id = a.creator_profile_id");
        String followers = "p.top_followers";
        String engagement = "p.top_engagement";
        if (query.platform() != null) {
            where.append(" join social_accounts sa on sa.creator_profile_id = p.id and sa.platform = :platform"
                    + " and sa.status = 'CONNECTED' and sa.followers is not null");
            params.put("platform", query.platform().name());
            followers = "sa.followers";
            engagement = "sa.engagement_rate";
        }
        where.append(" where a.campaign_id = :campaign and a.state in (:states)");
        if (query.text() != null && !query.text().isBlank()) {
            where.append(" and p.display_name ilike :text escape '!'");
            params.put("text", "%" + CampaignBrowseService.escapeLike(query.text().strip()) + "%");
        }

        int size = query.pageSize() < 1 ? DEFAULT_PAGE_SIZE : Math.min(query.pageSize(), MAX_PAGE_SIZE);
        long total = Objects.requireNonNull(jdbc.queryForObject("select count(*)" + where, params, Long.class));
        int pageCount = (int) Math.max(1, (total + size - 1) / size);
        int page = Math.min(Math.max(query.page(), 1), pageCount);
        params.put("limit", size);
        params.put("offset", (page - 1) * size);
        // FR-16: verified creators first, then the chosen sort; a creator who is no longer visible comes last.
        List<UUID> ids = jdbc.queryForList("select a.id" + where + " order by coalesce(p.verified, false) desc, "
                + query.sort().sql.formatted(followers, engagement) + " limit :limit offset :offset", params, UUID.class);

        Map<UUID, Application> byId = applications.findAllById(ids).stream()
                .collect(Collectors.toMap(Application::getId, Function.identity()));
        List<ApplicationView> rows = ids.stream().map(byId::get).filter(Objects::nonNull).map(ApplicationView::of).toList();
        CampaignCountsView counts = counts(List.of(campaignId)).getOrDefault(campaignId, CampaignCountsView.NONE_YET);
        // The answer shows what was new; from now on nothing on this campaign is.
        jdbc.update("update applications set seen_by_brand = true where campaign_id = :campaign and not seen_by_brand",
                Map.of("campaign", campaignId));
        return new Found(rows, total, page, size, counts);
    }

    private ApplicationView move(UUID applicationId, ApplicationState next, String action) {
        UUID userId = CurrentUser.id();
        return tx.execute(s -> {
            Application application = applications.findByIdForUpdate(applicationId)
                    .orElseThrow(ApplicationService::notFound);
            Campaign campaign = myCampaign(application.getCampaignId(), userId)
                    .orElseThrow(ApplicationService::notFound);
            ApplicationState from = application.getState();
            if (!from.canBrandMoveTo(next)) {
                throw invalidState("An application that is " + from.json() + " cannot become " + next.json());
            }
            if (campaign.getState() != CampaignState.OPEN && campaign.getState() != CampaignState.CLOSED) {
                throw invalidState("Applications are decided while the campaign is open or closed");
            }
            if (next == ApplicationState.ACCEPTED && !creatorProfiles.existsById(application.getCreatorProfileId())) {
                throw new ApiException(HttpStatus.CONFLICT, "creator_unavailable",
                        "This creator's account is not available, so the application cannot be accepted");
            }
            application.review(next, clock.instant());
            applications.saveAndFlush(application);
            audit.record("application", application.getId(), action, from.name(), next.name());
            ApplicationView view = ApplicationView.of(application);
            return next == ApplicationState.ACCEPTED ? view.withDeal(deals.open(application, campaign)) : view;
        });
    }

    /** The caller's own campaign; someone else's answers as if it did not exist (FR-03). */
    private Optional<Campaign> myCampaign(UUID campaignId, UUID userId) {
        return brandProfiles.findByUserId(userId).map(BrandProfile::getId)
                .flatMap(profileId -> campaigns.findById(campaignId)
                        .filter(campaign -> campaign.getBrandProfileId().equals(profileId)));
    }

    private static ApiException alreadyThere() {
        return new ApiException(HttpStatus.CONFLICT, "already_applied",
                "This creator already has an invitation or an application on this campaign");
    }

    private static ApiException invalidState(String message) {
        return new ApiException(HttpStatus.CONFLICT, "invalid_state", message);
    }
}
