package iq.wasla.deals;

import java.util.List;

import iq.wasla.deals.DealViews.DealSummaryView;

import org.springframework.stereotype.Component;

/** What the admin's overview reads of deals, so the admin module need not reach into this one. */
@Component
public class DealAdminReads {

    private final DealService deals;

    DealAdminReads(DealService deals) {
        this.deals = deals;
    }

    /** The disputed deals as list rows, the longest waiting first. Call as an admin, outside a transaction. */
    public List<DealSummaryView> disputesWaiting() {
        return deals.disputesWaiting();
    }
}
