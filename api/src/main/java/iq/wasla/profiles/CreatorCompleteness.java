package iq.wasla.profiles;

import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/**
 * How complete a creator's profile is (P-13), by the website's rules: five equal parts (photo,
 * bio, niches and languages, a connected account, a rate card with a rate for every platform).
 */
public record CreatorCompleteness(int percent, List<String> missing, List<Platform> platformsWithoutRate) {

    private static final int PARTS = 5;

    public static CreatorCompleteness of(boolean hasPhoto, String bio, int niches, int languages, int connectedAccounts,
            Collection<Platform> ratedPlatforms) {
        Set<Platform> unrated = EnumSet.allOf(Platform.class);
        unrated.removeAll(ratedPlatforms);

        List<String> missing = new ArrayList<>();
        if (!hasPhoto) {
            missing.add("photo");
        }
        if (bio == null || bio.isBlank()) {
            missing.add("bio");
        }
        if (niches == 0) {
            missing.add("niches");
        } else if (languages == 0) {
            missing.add("languages");
        }
        if (connectedAccounts == 0) {
            missing.add("account");
        }
        if (ratedPlatforms.isEmpty()) {
            missing.add("rate_card");
        } else if (!unrated.isEmpty()) {
            missing.add("rate_for_every_account");
        }
        int percent = Math.round((PARTS - missing.size()) * 100f / PARTS);
        return new CreatorCompleteness(percent, List.copyOf(missing), List.copyOf(unrated));
    }
}
