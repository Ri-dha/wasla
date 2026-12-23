package iq.wasla.campaigns;

import java.time.Clock;
import java.time.LocalDate;
import java.util.List;

import iq.wasla.common.rls.RlsContext;

import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * FR-09, FR-12: closes open campaigns once their application deadline has passed. Creators may
 * apply to the end of the deadline day in Baghdad, so a campaign closes after that midnight. One
 * whose deals have all ended already completes at once.
 */
@Component
public class CampaignCloseJob {

    private static final Logger log = LoggerFactory.getLogger(CampaignCloseJob.class);

    private final CampaignRepository campaigns;
    private final CampaignStateMachine states;
    private final CampaignCompletion completion;
    private final TransactionTemplate tx;
    private final Clock clock;

    CampaignCloseJob(CampaignRepository campaigns, CampaignStateMachine states, CampaignCompletion completion,
            TransactionTemplate tx, Clock clock) {
        this.campaigns = campaigns;
        this.states = states;
        this.completion = completion;
        this.tx = tx;
        this.clock = clock;
    }

    // lockAtLeastFor keeps a second instance whose clock is a little behind from running it again.
    @Scheduled(cron = "${wasla.jobs.campaign-close.cron:0 10 0 * * *}", zone = "Asia/Baghdad")
    @SchedulerLock(name = "campaign-close", lockAtMostFor = "PT10M", lockAtLeastFor = "PT1M")
    public void run() {
        int closed = closeExpired(clock);
        log.info("Closed {} campaign(s) past their application deadline", closed);
    }

    /** Closes every open campaign whose deadline is before today in Baghdad by {@code clock}; no lock. */
    public int closeExpired(Clock clock) {
        LocalDate today = CampaignRules.today(clock);
        return RlsContext.asSystem(tx, () -> {
            List<Campaign> expired = campaigns.findOpenWithDeadlineBefore(today);
            for (Campaign campaign : expired) {
                states.move(campaign, CampaignState.CLOSED, "closed_after_deadline");
                campaigns.saveAndFlush(campaign);
                completion.completeIfEnded(campaign.getId());
            }
            return expired.size();
        });
    }
}
