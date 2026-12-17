package iq.wasla.campaigns;

import java.time.Clock;
import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;

import iq.wasla.accounts.AccountGate;
import iq.wasla.campaigns.CampaignRules.Checked;
import iq.wasla.common.security.CurrentUser;
import iq.wasla.common.web.ApiException;
import iq.wasla.profiles.BrandProfile;
import iq.wasla.profiles.BrandProfileRepository;
import iq.wasla.reference.ReferenceData;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/** PRD C1, C2, FR-08, FR-09: the brand's side of campaigns. */
@Service
class CampaignService {

    private final CampaignRepository campaigns;
    private final BrandProfileRepository brandProfiles;
    private final ReferenceData reference;
    private final AccountGate gate;
    private final CampaignStateMachine states;
    private final TransactionTemplate tx;
    private final Clock clock;

    CampaignService(CampaignRepository campaigns, BrandProfileRepository brandProfiles, ReferenceData reference,
            AccountGate gate, CampaignStateMachine states, TransactionTemplate tx, Clock clock) {
        this.campaigns = campaigns;
        this.brandProfiles = brandProfiles;
        this.reference = reference;
        this.gate = gate;
        this.states = states;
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
