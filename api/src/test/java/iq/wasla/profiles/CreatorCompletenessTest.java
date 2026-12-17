package iq.wasla.profiles;

import static iq.wasla.profiles.Platform.INSTAGRAM;
import static iq.wasla.profiles.Platform.TIKTOK;
import static iq.wasla.profiles.Platform.YOUTUBE;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** P-13, FR-05: profile completeness, by the same rules and keys as the website's demo data. */
class CreatorCompletenessTest {

    private static final List<Platform> ALL = List.of(INSTAGRAM, TIKTOK, YOUTUBE);

    @Test
    @DisplayName("an empty profile is 0% and misses photo, bio, niches, account and rate card")
    void emptyProfile() {
        CreatorCompleteness c = CreatorCompleteness.of(false, null, 0, 0, 0, List.of());

        assertThat(c.percent()).isZero();
        assertThat(c.missing()).containsExactly("photo", "bio", "niches", "account", "rate_card");
        assertThat(c.platformsWithoutRate()).containsExactly(INSTAGRAM, TIKTOK, YOUTUBE);
    }

    @Test
    @DisplayName("a full profile with an account and a rate on every platform is 100%")
    void completeProfile() {
        CreatorCompleteness c = CreatorCompleteness.of(true, "Food in Baghdad", 2, 1, 1, ALL);

        assertThat(c.percent()).isEqualTo(100);
        assertThat(c.missing()).isEmpty();
        assertThat(c.platformsWithoutRate()).isEmpty();
    }

    @Test
    @DisplayName("with no connected account yet, 'account' is always missing: the most a profile reaches is 80%")
    void noAccountCapsAtEighty() {
        CreatorCompleteness c = CreatorCompleteness.of(true, "Bio", 3, 2, 0, ALL);

        assertThat(c.percent()).isEqualTo(80);
        assertThat(c.missing()).containsExactly("account");
    }

    @Test
    @DisplayName("niches and languages share one part: languages are asked for only once a niche is chosen")
    void nichesThenLanguages() {
        assertThat(CreatorCompleteness.of(true, "Bio", 0, 0, 1, ALL).missing()).containsExactly("niches");
        assertThat(CreatorCompleteness.of(true, "Bio", 0, 2, 1, ALL).missing()).containsExactly("niches");
        assertThat(CreatorCompleteness.of(true, "Bio", 1, 0, 1, ALL).missing()).containsExactly("languages");
        assertThat(CreatorCompleteness.of(true, "Bio", 1, 0, 1, ALL).percent()).isEqualTo(80);
    }

    @Test
    @DisplayName("a rate card that skips a platform counts as 'rate_for_every_account' and lists the platforms without a rate")
    void rateForEveryPlatform() {
        CreatorCompleteness c = CreatorCompleteness.of(true, "Bio", 1, 1, 1, List.of(TIKTOK, TIKTOK));

        assertThat(c.missing()).containsExactly("rate_for_every_account");
        assertThat(c.platformsWithoutRate()).containsExactly(INSTAGRAM, YOUTUBE);
        assertThat(c.percent()).isEqualTo(80);
    }

    @Test
    @DisplayName("a blank bio is a missing bio, and each missing part costs 20%")
    void blankBioAndWeights() {
        CreatorCompleteness c = CreatorCompleteness.of(false, "   ", 1, 1, 1, ALL);

        assertThat(c.missing()).containsExactly("photo", "bio");
        assertThat(c.percent()).isEqualTo(60);
    }
}
