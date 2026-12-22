package iq.wasla.deals;

import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import iq.wasla.campaigns.Application;
import iq.wasla.campaigns.Campaign;
import iq.wasla.campaigns.CampaignRules;
import iq.wasla.campaigns.DealOpener;
import iq.wasla.common.audit.AuditLogService;
import iq.wasla.payments.PaymentTrigger;
import iq.wasla.profiles.DeliverableFormat;
import iq.wasla.profiles.Platform;

import org.springframework.stereotype.Component;

/** FR-17: an accepted application or invitation becomes a negotiating deal with version 1 of the terms. */
@Component
class DealOpening implements DealOpener {

    static final int FIRST_REVISIONS = 1;
    static final UsageRights FIRST_USAGE_RIGHTS = UsageRights.ORGANIC_REPOST_3M;
    static final int PAYMENT_DAYS = 7;
    /** Only for a campaign with no content date, which a published campaign always has. */
    static final int CONTENT_DAYS = 21;

    private final DealRepository deals;
    private final ContractTermsRepository terms;
    private final AuditLogService audit;
    private final Clock clock;

    DealOpening(DealRepository deals, ContractTermsRepository terms, AuditLogService audit, Clock clock) {
        this.deals = deals;
        this.terms = terms;
        this.audit = audit;
        this.clock = clock;
    }

    @Override
    public UUID open(Application application, Campaign campaign) {
        Long price = application.getProposedPrice() != null ? application.getProposedPrice() : campaign.getBudgetMin();
        if (price == null) {
            throw new IllegalStateException("Application " + application.getId() + " has no price to open a deal with");
        }
        Deal deal = deals.saveAndFlush(new Deal(campaign.getId(), campaign.getBrandProfileId(),
                application.getCreatorProfileId(), application.getId()));
        ContractTerms first = terms.saveAndFlush(
                ContractTerms.firstDraft(deal.getId(), firstDraft(campaign, price, CampaignRules.today(clock))));
        audit.record("deal", deal.getId(), "opened", null, DealState.NEGOTIATING.name());
        audit.record("contract_terms", first.getId(), "drafted", null, "DRAFT");
        return deal.getId();
    }

    /**
     * One deliverable per deliverable type of the campaign, due on its content date. Half the price
     * when work starts, due a week from today; the rest, with any odd dinar, after the last
     * approval, due a week after the content date.
     */
    static TermsContent firstDraft(Campaign campaign, long price, LocalDate today) {
        LocalDate contentDate = campaign.getContentDueDate() != null ? campaign.getContentDueDate()
                : today.plusDays(CONTENT_DAYS);
        Set<DeliverableFormat> types = campaign.getDeliverableTypes().isEmpty() ? Set.of(DeliverableFormat.POST)
                : campaign.getDeliverableTypes();
        List<TermsDeliverable> deliverables = types.stream().sorted()
                .map(type -> new TermsDeliverable("1 " + type.json(), type, platformFor(campaign, type), contentDate))
                .toList();
        long first = price / 2;
        TermsPayment last = new TermsPayment(PaymentTrigger.AFTER_APPROVAL, price - first, contentDate.plusDays(PAYMENT_DAYS));
        List<TermsPayment> payments = first == 0 ? List.of(last)
                : List.of(new TermsPayment(PaymentTrigger.ON_START, first, today.plusDays(PAYMENT_DAYS)), last);
        return new TermsContent(deliverables, price, FIRST_REVISIONS, FIRST_USAGE_RIGHTS, payments);
    }

    private static Platform platformFor(Campaign campaign, DeliverableFormat type) {
        return campaign.getPlatforms().stream().sorted().filter(platform -> platform.formats().contains(type)).findFirst()
                .orElseGet(() -> List.of(Platform.values()).stream()
                        .filter(platform -> platform.formats().contains(type)).findFirst().orElseThrow());
    }
}
