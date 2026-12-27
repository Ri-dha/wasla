package iq.wasla.campaigns;

import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import iq.wasla.accounts.AccountGate;
import iq.wasla.campaigns.BrandCampaignListView.BrandCampaignRowView;
import iq.wasla.campaigns.BrandCampaignListView.CampaignStateCountsView;
import iq.wasla.campaigns.CampaignRules.Checked;
import iq.wasla.common.security.CurrentUser;
import iq.wasla.common.web.ApiException;
import iq.wasla.profiles.BrandProfile;
import iq.wasla.profiles.BrandProfileDtos.BrandProfileView;
import iq.wasla.profiles.BrandProfileRepository;
import iq.wasla.profiles.BrandProfileService;
import iq.wasla.profiles.CreatorProfileService;
import iq.wasla.reference.ReferenceData;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/** PRD C1, C2, FR-08, FR-09: the brand's side of campaigns, and one campaign as each role sees it. */
@Service
class CampaignService {

    static final int MAX_CLOSING_NOTE_LENGTH = 1_000;

    private final CampaignRepository campaigns;
    private final BrandProfileRepository brandProfiles;
    private final BrandProfileService brands;
    private final ReferenceData reference;
    private final AccountGate gate;
    private final CampaignStateMachine states;
    private final ApplicationService applications;
    private final ApplicationReviewService reviews;
    private final CreatorProfileService creators;
    private final CampaignCompletion completion;
    private final TransactionTemplate tx;
    private final Clock clock;

    CampaignService(CampaignRepository campaigns, BrandProfileRepository brandProfiles, BrandProfileService brands,
            ReferenceData reference, AccountGate gate, CampaignStateMachine states, ApplicationService applications,
            ApplicationReviewService reviews, CreatorProfileService creators, CampaignCompletion completion,
            TransactionTemplate tx, Clock clock) {
        this.campaigns = campaigns;
        this.brandProfiles = brandProfiles;
        this.brands = brands;
        this.reference = reference;
        this.gate = gate;
        this.states = states;
        this.applications = applications;
        this.reviews = reviews;
        this.creators = creators;
        this.completion = completion;
        this.tx = tx;
        this.clock = clock;
    }

    CampaignView create(CampaignRequest request) {
        Checked input = CampaignRules.check(request, reference.lists());
        return tx.execute(s -> {
            Campaign campaign = new Campaign(myProfileId(), input.title());
            apply(campaign, input);
            return CampaignView.of(campaigns.saveAndFlush(campaign));
        });
    }

    CampaignView update(UUID id, CampaignRequest request) {
        Checked input = CampaignRules.check(request, reference.lists());
        return tx.execute(s -> {
            Campaign campaign = mine(id);
            switch (campaign.getState()) {
                case DRAFT -> apply(campaign, input);
                case OPEN -> applyToOpen(campaign, input);
                case CLOSED, COMPLETED -> throw invalidState("A campaign that is closed cannot be edited");
            }
            return CampaignView.of(campaigns.saveAndFlush(campaign));
        });
    }

    void delete(UUID id) {
        tx.executeWithoutResult(s -> {
            Campaign campaign = mine(id);
            if (campaign.getState() != CampaignState.DRAFT) {
                throw invalidState("Only a draft can be deleted");
            }
            campaigns.delete(campaign);
        });
    }

    /** FR-02, FR-08: a verified, approved account publishes a draft that has every C1 field. */
    CampaignView publish(UUID id) {
        return tx.execute(s -> {
            Campaign campaign = mine(id);
            gate.requireVerifiedAndApproved(CurrentUser.id());
            if (campaign.getState() != CampaignState.DRAFT) {
                throw invalidState("Only a draft can be published");
            }
            Map<String, String> missing = CampaignRules.missingToPublish(campaign, CampaignRules.today(clock));
            if (!missing.isEmpty()) {
                throw ApiException.invalidFields(missing);
            }
            states.move(campaign, CampaignState.OPEN, "published");
            return CampaignView.of(campaigns.saveAndFlush(campaign));
        });
    }

    CampaignView close(UUID id) {
        tx.executeWithoutResult(s -> {
            Campaign campaign = mine(id);
            states.move(campaign, CampaignState.CLOSED, "closed");
            campaigns.saveAndFlush(campaign);
        });
        return afterClosing(id);
    }

    /** FR-09: an admin can close any open campaign, with a note its brand reads. */
    CampaignView closeAsAdmin(UUID id, String rawNote) {
        String note = rawNote == null ? "" : rawNote.strip();
        if (note.isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "note_required", "Tell the brand why the campaign is closed");
        }
        if (note.length() > MAX_CLOSING_NOTE_LENGTH) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "note_too_long", "The note is longer than 1,000 characters");
        }
        tx.executeWithoutResult(s -> {
            Campaign campaign = campaigns.findByIdForUpdate(id).orElseThrow(CampaignService::notFound);
            // Before the move, whose audit row flushes the campaign: the database takes the note only with the close.
            campaign.closedByAdmin(note);
            states.move(campaign, CampaignState.CLOSED, "closed_by_admin");
            campaigns.saveAndFlush(campaign);
        });
        return afterClosing(id);
    }

    /** FR-09: closing completes a campaign whose deals have all ended already. */
    private CampaignView afterClosing(UUID id) {
        completion.settle(id);
        return tx.execute(s -> CampaignView.of(campaigns.findById(id).orElseThrow(CampaignService::notFound)));
    }

    BrandCampaignListView listMine(CampaignState state) {
        return tx.execute(s -> {
            List<Campaign> mine = campaigns.findByBrandProfileIdOrderByCreatedAtDescIdDesc(myProfileId());
            List<Campaign> shown = mine.stream().filter(campaign -> state == null || campaign.getState() == state).toList();
            Map<UUID, CampaignCountsView> counts = reviews.counts(shown.stream().map(Campaign::getId).toList());
            List<BrandCampaignRowView> rows = shown.stream()
                    .map(campaign -> new BrandCampaignRowView(CampaignView.of(campaign),
                            counts.getOrDefault(campaign.getId(), CampaignCountsView.NONE_YET)))
                    .toList();
            return new BrandCampaignListView(rows, new CampaignStateCountsView(count(mine, CampaignState.DRAFT),
                    count(mine, CampaignState.OPEN), count(mine, CampaignState.CLOSED),
                    count(mine, CampaignState.COMPLETED), mine.size()));
        });
    }

    /** The owner and admins get the counts; a creator who may see the campaign gets their own side of it. */
    CampaignDetailView detail(UUID id, boolean admin, boolean creator) {
        UUID userId = CurrentUser.id();
        record Loaded(CampaignView campaign, CampaignCountsView counts, ApplicationService.CreatorSide creatorSide,
                Integer closesInDays) {
        }
        Loaded loaded = tx.execute(s -> {
            Campaign found = campaigns.findById(id).orElseThrow(CampaignService::notFound);
            boolean owner = brandProfiles.findByUserId(userId)
                    .filter(profile -> profile.getId().equals(found.getBrandProfileId())).isPresent();
            // Row-level security lets a creator read exactly the campaigns they may see: open ones of
            // visible brands and those they have an application on. Another brand gets nothing here.
            if (!owner && !admin && !creator) {
                throw notFound();
            }
            return new Loaded(CampaignView.of(found),
                    owner || admin ? reviews.counts(List.of(id)).getOrDefault(id, CampaignCountsView.NONE_YET) : null,
                    owner || admin ? null : applications.creatorSide(found),
                    owner || admin ? null : CampaignBrowseService.closesInDays(found.getApplicationDeadline(),
                            CampaignRules.today(clock)));
        });
        CampaignView campaign = loaded.campaign();
        if (loaded.creatorSide() == null) {
            BrandProfileView brand = admin ? brands.byId(campaign.brandId(), true) : brands.mine(userId);
            return CampaignDetailView.forOwnerOrAdmin(campaign, brand, loaded.counts());
        }
        ApplicationService.CreatorSide side = loaded.creatorSide();
        // A creator with an application keeps the page, brand included, even if the brand is suspended later.
        return new CampaignDetailView(campaign, brands.byId(campaign.brandId(), true), null, side.myApplication(),
                ApplicationService.ELIGIBLE, loaded.closesInDays(),
                new ApplyAsView(creators.myRef(), List.of(), side.suggestedRate(), side.blockedBy()));
    }

    private static long count(List<Campaign> campaigns, CampaignState state) {
        return campaigns.stream().filter(campaign -> campaign.getState() == state).count();
    }

    private static void apply(Campaign campaign, Checked input) {
        campaign.editText(input.title(), input.summary(), input.brief(), input.requirements());
        campaign.editDates(input.applicationDeadline(), input.contentDueDate());
        campaign.editTerms(input.platforms(), input.deliverableTypes(), input.budgetMin(), input.budgetMax(),
                input.nicheIds(), input.targetCountry(), input.followerMin());
    }

    /** Once open, creators have read the terms: only the text changes, and the two dates only move later. */
    private void applyToOpen(Campaign campaign, Checked input) {
        CampaignRules.lockedChange(campaign, input).ifPresent(field -> {
            throw ApiException.aboutField(HttpStatus.CONFLICT, "invalid_state", field,
                    "This cannot change once the campaign is open");
        });
        if (input.brief() == null) {
            throw ApiException.invalidField("brief", "Write the brief");
        }
        campaign.editText(input.title(), input.summary(), input.brief(), input.requirements());
        campaign.editDates(
                laterOnly("applicationDeadline", campaign.getApplicationDeadline(), input.applicationDeadline()),
                laterOnly("contentDueDate", campaign.getContentDueDate(), input.contentDueDate()));
    }

    private LocalDate laterOnly(String field, LocalDate current, LocalDate wanted) {
        if (wanted == null || wanted.isBefore(current)) {
            throw ApiException.aboutField(HttpStatus.CONFLICT, "invalid_state", field,
                    "Once the campaign is open this date can only move later");
        }
        if (!wanted.equals(current) && wanted.isBefore(CampaignRules.today(clock))) {
            throw ApiException.invalidField(field, "Choose today or a later day");
        }
        return wanted;
    }

    private UUID myProfileId() {
        return brandProfiles.findByUserId(CurrentUser.id()).map(BrandProfile::getId)
                .orElseThrow(CampaignService::notFound);
    }

    /** The caller's own campaign, locked for the change. Someone else's answers as if it did not exist (FR-03). */
    private Campaign mine(UUID id) {
        UUID profileId = myProfileId();
        return campaigns.findByIdForUpdate(id).filter(c -> c.getBrandProfileId().equals(profileId))
                .orElseThrow(CampaignService::notFound);
    }

    static ApiException notFound() {
        return new ApiException(HttpStatus.NOT_FOUND, "campaign_not_found", "Campaign not found");
    }

    private static ApiException invalidState(String message) {
        return new ApiException(HttpStatus.CONFLICT, "invalid_state", message);
    }
}
