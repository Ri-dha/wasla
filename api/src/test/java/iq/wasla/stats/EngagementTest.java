package iq.wasla.stats;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

import iq.wasla.stats.PlatformAdapter.Post;
import iq.wasla.stats.PlatformAdapter.Reading;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** FR-06, PRD "Platform stats": one engagement formula for every platform (THE-24 ST-05). */
class EngagementTest {

    @Test
    @DisplayName("FR-06: engagement rate is (likes + comments) on the last 12 posts, per post, over followers, in percent")
    void formulaOnKnownPosts() {
        List<Post> posts = new ArrayList<>();
        for (int i = 0; i < 12; i++) {
            posts.add(new Post(10_000, 450, 50));
        }

        SnapshotNumbers numbers = SnapshotNumbers.of(new Reading(10_000, posts, null, null));

        // (12 x 500) / 12 posts / 10,000 followers = 5%
        assertThat(numbers.engagementRate()).isEqualByComparingTo("5.0");
        assertThat(numbers.postsCounted()).isEqualTo(12);
        assertThat(numbers.avgViews()).isEqualTo(10_000);
        assertThat(numbers.avgLikes()).isEqualTo(450);
        assertThat(numbers.avgComments()).isEqualTo(50);
    }

    @Test
    @DisplayName("FR-06: only the newest 12 posts count, and the rate keeps one decimal")
    void onlyTheLastTwelve() {
        List<Post> posts = new ArrayList<>();
        for (int i = 0; i < 12; i++) {
            posts.add(new Post(2_000, 100 + i, 7));
        }
        posts.add(new Post(9_000_000, 9_000_000, 9_000_000));

        SnapshotNumbers numbers = SnapshotNumbers.of(new Reading(3_000, posts, null, null));

        // likes 100..111 = 1,266, comments 84: 1,350 / 12 / 3,000 = 3.75%, shown as 3.8
        assertThat(numbers.engagementRate()).isEqualByComparingTo("3.8");
        assertThat(numbers.postsCounted()).isEqualTo(12);
        assertThat(numbers.avgViews()).isEqualTo(2_000);
    }

    @Test
    @DisplayName("FR-06: an account with fewer than 12 posts is divided by the posts it has")
    void fewerPosts() {
        SnapshotNumbers numbers = SnapshotNumbers.of(new Reading(1_000,
                List.of(new Post(500, 40, 10), new Post(700, 60, 10), new Post(900, 80, 10)), null, null));

        // 210 / 3 / 1,000 = 7%
        assertThat(numbers.engagementRate()).isEqualByComparingTo("7.0");
        assertThat(numbers.postsCounted()).isEqualTo(3);
        assertThat(numbers.avgViews()).isEqualTo(700);
    }

    @Test
    @DisplayName("FR-06: no followers or no posts gives a rate of zero, never a division by zero")
    void nothingToDivideBy() {
        assertThat(SnapshotNumbers.of(new Reading(0, List.of(new Post(10, 5, 1)), null, null)).engagementRate())
                .isEqualByComparingTo(BigDecimal.ZERO);
        SnapshotNumbers empty = SnapshotNumbers.of(new Reading(5_000, List.of(), null, null));
        assertThat(empty.engagementRate()).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(empty.avgViews()).isZero();
        assertThat(SnapshotNumbers.of(new Reading(5_000, null, null, null)).postsCounted()).isZero();
    }
}
