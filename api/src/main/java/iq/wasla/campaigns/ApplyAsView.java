package iq.wasla.campaigns;

import java.util.List;

import iq.wasla.profiles.CreatorRefView;
import iq.wasla.profiles.DeliverableFormat;
import iq.wasla.profiles.Platform;

/**
 * What the apply form shows a creator. {@code stats} is empty until platforms connect (THE-24);
 * {@code blockedBy} is the code applying would be refused with right now, or null.
 */
public record ApplyAsView(CreatorRefView creator, List<PlatformStat> stats, SuggestedRate suggestedRate,
        String blockedBy) {

    public record PlatformStat(Platform platform, long followers, double engagementRate) {
    }

    public record SuggestedRate(Platform platform, DeliverableFormat format, long price) {
    }
}
