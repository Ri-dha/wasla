package iq.wasla.deals;

import java.util.UUID;

/** Told of each approved deliverable once its approval is stored. An implementation must neither wait nor throw. */
public interface ApprovedPosts {

    void approved(UUID deliverableId);
}
