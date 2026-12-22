package iq.wasla.campaigns;

import java.util.UUID;

/**
 * FR-17: opens the deal an accepted application or invitation leads to. The deals module
 * implements it, so campaigns need not know about deals.
 */
public interface DealOpener {

    /**
     * Call inside the transaction that accepted the application, after it is flushed. Returns the
     * new deal's id; the deal is negotiating and holds version 1 of the terms.
     */
    UUID open(Application application, Campaign campaign);
}
