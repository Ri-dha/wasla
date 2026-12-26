package iq.wasla.deals;

import java.util.List;
import java.util.UUID;

import iq.wasla.campaigns.Application;
import iq.wasla.campaigns.ApplicationRepository;
import iq.wasla.campaigns.ApplicationState;
import iq.wasla.campaigns.Campaign;
import iq.wasla.campaigns.CampaignRepository;
import iq.wasla.campaigns.DealOpener;
import iq.wasla.common.rls.RlsContext;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * FR-17: applications accepted before deals existed (THE-16, THE-17) get their deal at start-up.
 * FR-23: deals opened before threads existed (THE-21) get their opening line, dated when the deal
 * was created. Running it again, or on two instances at once, opens and writes nothing twice.
 */
@Component
class DealBackfill implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(DealBackfill.class);

    private final ApplicationRepository applications;
    private final CampaignRepository campaigns;
    private final DealRepository deals;
    private final DealOpener opener;
    private final JdbcTemplate jdbc;
    private final TransactionTemplate tx;

    DealBackfill(ApplicationRepository applications, CampaignRepository campaigns, DealRepository deals, DealOpener opener,
            JdbcTemplate jdbc, TransactionTemplate tx) {
        this.applications = applications;
        this.campaigns = campaigns;
        this.deals = deals;
        this.opener = opener;
        this.jdbc = jdbc;
        this.tx = tx;
    }

    @Override
    public void run(ApplicationArguments args) {
        int opened = backfill();
        if (opened > 0) {
            log.info("Opened {} deals for applications accepted before deals existed.", opened);
        }
        int lines = backfillOpeningLines();
        if (lines > 0) {
            log.info("Wrote the opening line of {} deals opened before threads existed.", lines);
        }
    }

    /** A deal made without terms, which only a test makes, is left alone. */
    int backfillOpeningLines() {
        return RlsContext.asSystem(tx, () -> jdbc.queryForObject("""
                select count(*) from (
                    select app.write_opening_line(d.id) from deals d
                    where not exists (select 1 from messages m where m.deal_id = d.id and m.system_event = 'deal_created')
                      and exists (select 1 from contract_terms t where t.deal_id = d.id and t.version = 1)) written
                """, Integer.class));
    }

    int backfill() {
        return RlsContext.asSystem(tx, () -> {
            List<UUID> waiting = jdbc.queryForList("""
                    select a.id from applications a
                    where a.state = 'ACCEPTED' and not exists (select 1 from deals d where d.application_id = a.id)
                    order by a.decided_at, a.id
                    """, UUID.class);
            int opened = 0;
            for (UUID id : waiting) {
                // The lock waits for another instance doing the same; the second look then finds its deal.
                Application application = applications.findByIdForUpdate(id).orElse(null);
                if (application == null || application.getState() != ApplicationState.ACCEPTED
                        || deals.findByApplicationId(id).isPresent()) {
                    continue;
                }
                Campaign campaign = campaigns.findById(application.getCampaignId()).orElseThrow();
                if (application.getProposedPrice() == null && campaign.getBudgetMin() == null) {
                    log.warn("Accepted application {} has no price: no deal opened.", id);
                    continue;
                }
                opener.open(application, campaign);
                opened++;
            }
            return opened;
        });
    }
}
