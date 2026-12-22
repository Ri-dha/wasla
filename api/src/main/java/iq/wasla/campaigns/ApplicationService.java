package iq.wasla.campaigns;

import java.time.Clock;
import java.time.Duration;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import iq.wasla.accounts.AccountGate;
import iq.wasla.campaigns.ApplyAsView.SuggestedRate;
import iq.wasla.campaigns.MyApplicationsView.CampaignSummary;
import iq.wasla.campaigns.MyApplicationsView.Counts;
import iq.wasla.campaigns.MyApplicationsView.MyApplicationRow;
import iq.wasla.common.audit.AuditLogService;
import iq.wasla.common.ratelimit.RateLimiter;
import iq.wasla.common.security.CurrentUser;
import iq.wasla.common.web.ApiException;
import iq.wasla.profiles.BrandProfileService;
import iq.wasla.profiles.BrandRefView;
import iq.wasla.profiles.CreatorProfile;
import iq.wasla.profiles.CreatorProfileRepository;
import iq.wasla.profiles.CreatorRateCard;
import iq.wasla.profiles.CreatorRateCardRepository;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/** PRD C4, C6, FR-02, FR-11, FR-12, FR-14: a creator applies to a campaign, withdraws, answers invitations, and follows their applications. */
@Service
class ApplicationService {

    static final int MAX_PITCH_LENGTH = 1000;
    static final int APPLIES_PER_HOUR = 20;

    /**
     * FR-11: a campaign's follower minimum is shown but not enforced until follower counts exist
     * (THE-24 to THE-28). Enforcement goes here and in {@link #refusal}.
     */
    static final boolean ELIGIBLE = true;

    /** What a campaign's page shows the creator who is looking at it; read inside one transaction. */
    record CreatorSide(ApplicationView myApplication, SuggestedRate suggestedRate, String blockedBy) {
    }

    private final ApplicationRepository applications;
    private final CampaignRepository campaigns;
    private final CreatorProfileRepository creators;
    private final CreatorRateCardRepository rates;
    private final BrandProfileService brands;
    private final AccountGate gate;
    private final DealOpener deals;
    private final AuditLogService audit;
    private final RateLimiter rateLimiter;
    private final JdbcTemplate jdbc;
    private final TransactionTemplate tx;
    private final Clock clock;

    ApplicationService(ApplicationRepository applications, CampaignRepository campaigns,
            CreatorProfileRepository creators, CreatorRateCardRepository rates, BrandProfileService brands,
            AccountGate gate, DealOpener deals, AuditLogService audit, RateLimiter rateLimiter, JdbcTemplate jdbc, TransactionTemplate tx,
            Clock clock) {
        this.applications = applications;
        this.campaigns = campaigns;
        this.creators = creators;
        this.rates = rates;
        this.brands = brands;
        this.gate = gate;
        this.deals = deals;
        this.audit = audit;
        this.rateLimiter = rateLimiter;
        this.jdbc = jdbc;
        this.tx = tx;
        this.clock = clock;
    }

    ApplicationView apply(UUID campaignId, ApplyRequest request) {
        UUID userId = CurrentUser.id();
        rateLimiter.check("apply:" + userId, APPLIES_PER_HOUR, Duration.ofHours(1));
        try {
            return tx.execute(s -> {
                gate.requireVerifiedAndApproved(userId);
                UUID profileId = myProfileId(userId);
                Campaign campaign = campaigns.findById(campaignId).orElseThrow(CampaignService::notFound);
                Application existing = applications.findOnCampaignForUpdate(campaignId, profileId).orElse(null);
                refusal(campaign, existing).ifPresent(refused -> {
                    throw refused;
                });

                Map<String, String> errors = new LinkedHashMap<>();
                String pitch = request == null || request.pitch() == null ? "" : request.pitch().strip();
                if (pitch.isEmpty() || pitch.length() > MAX_PITCH_LENGTH) {
                    errors.put("pitch", "Write a pitch of up to 1,000 characters");
                }
                Long price = request == null ? null
                        : CampaignRules.amount(request.proposedPrice(), 1, CampaignRules.MAX_BUDGET).orElse(null);
                if (price == null) {
                    errors.put("proposedPrice", "Enter a price in whole dinars, up to 1,000,000,000");
                }
                if (!errors.isEmpty()) {
                    throw ApiException.invalidFields(errors);
                }

                String from = existing == null ? null : existing.getState().name();
                Application application;
                if (existing == null) {
                    application = new Application(campaignId, profileId, pitch, price, clock.instant());
                } else {
                    application = existing;
                    application.send(pitch, price, clock.instant());
                }
                applications.saveAndFlush(application);
                audit.record("application", application.getId(), "applied", from, ApplicationState.APPLIED.name());
                return ApplicationView.of(application);
            });
        } catch (DataIntegrityViolationException e) {
            // Two requests at once: the second meets the one-row-per-campaign-and-creator key.
            throw alreadyApplied();
        }
    }

    ApplicationView withdraw(UUID applicationId) {
        UUID userId = CurrentUser.id();
        return tx.execute(s -> {
            Application application = applications.findOwnForUpdate(applicationId, myProfileId(userId))
                    .orElseThrow(ApplicationService::notFound);
            ApplicationState from = application.getState();
            if (!from.canWithdraw()) {
                throw new ApiException(HttpStatus.CONFLICT, "invalid_state",
                        "An application that is " + from.json() + " cannot be withdrawn");
            }
            application.withdraw(clock.instant());
            applications.saveAndFlush(application);
            audit.record("application", application.getId(), "withdrawn", from.name(), ApplicationState.WITHDRAWN.name());
            return ApplicationView.of(application);
        });
    }

    /** FR-14, FR-17: the creator's yes, their price and the deal it opens, in one transaction. */
    ApplicationView acceptInvitation(UUID applicationId, AcceptInvitationRequest request) {
        UUID userId = CurrentUser.id();
        return tx.execute(s -> {
            gate.requireVerifiedAndApproved(userId);
            Application application = myInvitation(applicationId, userId);
            Campaign campaign = campaigns.findById(application.getCampaignId()).orElseThrow(ApplicationService::notFound);
            if (!takingApplications(campaign)) {
                throw new ApiException(HttpStatus.CONFLICT, "invalid_state",
                        "An invitation is accepted while the campaign is open");
            }
            Long price = request == null || request.proposedPrice() == null ? campaign.getBudgetMin()
                    : CampaignRules.amount(request.proposedPrice(), 1, CampaignRules.MAX_BUDGET).orElse(null);
            if (price == null) {
                throw ApiException.invalidField("proposedPrice", "Enter a price in whole dinars, up to 1,000,000,000");
            }
            application.acceptInvitation(price, clock.instant());
            applications.saveAndFlush(application);
            audit.record("application", application.getId(), "invitation_accepted", ApplicationState.INVITED.name(),
                    ApplicationState.ACCEPTED.name());
            return ApplicationView.of(application).withDeal(deals.open(application, campaign));
        });
    }

    ApplicationView declineInvitation(UUID applicationId) {
        UUID userId = CurrentUser.id();
        return tx.execute(s -> {
            Application application = myInvitation(applicationId, userId);
            application.declineInvitation(clock.instant());
            applications.saveAndFlush(application);
            audit.record("application", application.getId(), "invitation_declined", ApplicationState.INVITED.name(),
                    ApplicationState.DECLINED.name());
            return ApplicationView.of(application);
        });
    }

    MyApplicationsView listMine() {
        UUID userId = CurrentUser.id();
        record Loaded(ApplicationView application, CampaignView campaign, String dealState) {
        }
        List<Loaded> loaded = tx.execute(s -> {
            List<Application> mine = applications.findByCreatorProfileIdOrderByAppliedAtDescIdDesc(myProfileId(userId));
            Map<UUID, Campaign> byId = campaigns
                    .findAllById(mine.stream().map(Application::getCampaignId).toList()).stream()
                    .collect(Collectors.toMap(Campaign::getId, Function.identity()));
            return mine.stream().filter(application -> byId.containsKey(application.getCampaignId()))
                    .map(application -> new Loaded(ApplicationView.of(application),
                            CampaignView.of(byId.get(application.getCampaignId())), application.getDealState()))
                    .toList();
        });
        Map<UUID, BrandRefView> brandRefs = brands.refs(
                loaded.stream().map(row -> row.campaign().brandId()).collect(Collectors.toSet()));
        List<MyApplicationRow> all = loaded.stream()
                .map(row -> new MyApplicationRow(row.application(), CampaignSummary.of(row.campaign()),
                        brandRefs.get(row.campaign().brandId()), row.dealState()))
                .toList();
        List<MyApplicationRow> rows = all.stream().filter(row -> row.application().state() != ApplicationState.INVITED
                && row.application().state() != ApplicationState.DECLINED).toList();
        return new MyApplicationsView(
                all.stream().filter(row -> row.application().state() == ApplicationState.INVITED).toList(), rows,
                new Counts(rows.size(), count(rows, ApplicationState.APPLIED), count(rows, ApplicationState.SHORTLISTED),
                        count(rows, ApplicationState.ACCEPTED), count(rows, ApplicationState.REJECTED),
                        count(rows, ApplicationState.WITHDRAWN)));
    }

    /** Call inside the transaction that loaded the campaign, as the creator who is looking at it. */
    CreatorSide creatorSide(Campaign campaign) {
        UUID userId = CurrentUser.id();
        UUID profileId = myProfileId(userId);
        Application existing = applications.findByCampaignIdAndCreatorProfileId(campaign.getId(), profileId).orElse(null);
        SuggestedRate suggested = rates.findByCreatorProfileIdOrderByCreatedAtAscIdAsc(profileId).stream()
                .filter(rate -> campaign.getPlatforms().contains(rate.getPlatform())
                        && campaign.getDeliverableTypes().contains(rate.getFormat()))
                .min(Comparator.comparingLong(CreatorRateCard::getPrice))
                .map(rate -> new SuggestedRate(rate.getPlatform(), rate.getFormat(), rate.getPrice()))
                .orElse(null);
        String blockedBy;
        try {
            gate.requireVerifiedAndApproved(userId);
            blockedBy = refusal(campaign, existing).map(ApiException::code).orElse(null);
        } catch (ApiException gated) {
            blockedBy = gated.code();
        }
        return new CreatorSide(existing == null ? null : ApplicationView.of(existing), suggested, blockedBy);
    }

    private Application myInvitation(UUID applicationId, UUID userId) {
        Application application = applications.findOwnForUpdate(applicationId, myProfileId(userId))
                .orElseThrow(ApplicationService::notFound);
        if (application.getState() != ApplicationState.INVITED) {
            throw new ApiException(HttpStatus.CONFLICT, "invalid_state",
                    "An application that is " + application.getState().json() + " is not an invitation waiting for an answer");
        }
        return application;
    }

    private boolean takingApplications(Campaign campaign) {
        return campaign.getState() == CampaignState.OPEN && Boolean.TRUE.equals(jdbc.queryForObject(
                "select app.is_visible_brand(?)", Boolean.class, campaign.getBrandProfileId()));
    }

    /** Why a creator who passed the account gate still cannot apply, in the order the checks run. */
    private Optional<ApiException> refusal(Campaign campaign, Application existing) {
        if (!takingApplications(campaign)) {
            return Optional.of(new ApiException(HttpStatus.CONFLICT, "invalid_state",
                    "This campaign is not taking applications"));
        }
        if (campaign.getApplicationDeadline().isBefore(CampaignRules.today(clock))) {
            return Optional.of(new ApiException(HttpStatus.CONFLICT, "deadline_passed",
                    "The application deadline has passed"));
        }
        if (existing != null && !existing.getState().canApplyAgain()) {
            return Optional.of(alreadyApplied());
        }
        return Optional.empty();
    }

    private UUID myProfileId(UUID userId) {
        return creators.findByUserId(userId).map(CreatorProfile::getId).orElseThrow(
                () -> new ApiException(HttpStatus.NOT_FOUND, "profile_not_found", "Profile not found"));
    }

    private static long count(List<MyApplicationRow> rows, ApplicationState state) {
        return rows.stream().filter(row -> row.application().state() == state).count();
    }

    private static ApiException alreadyApplied() {
        return new ApiException(HttpStatus.CONFLICT, "already_applied", "You have already applied to this campaign");
    }

    static ApiException notFound() {
        return new ApiException(HttpStatus.NOT_FOUND, "application_not_found", "Application not found");
    }
}
