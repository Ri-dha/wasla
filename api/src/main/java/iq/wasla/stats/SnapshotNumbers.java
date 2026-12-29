package iq.wasla.stats;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;

import iq.wasla.stats.PlatformAdapter.Post;
import iq.wasla.stats.PlatformAdapter.Reading;

/**
 * The numbers of one snapshot, worked out from what the platform said (ST-05, PRD "Platform
 * stats"): engagement rate = (likes + comments) on the last 12 posts, divided by the posts, divided
 * by the followers, as a percentage with one decimal. One formula for every platform.
 */
public record SnapshotNumbers(long followers, int postsCounted, long avgViews, long avgLikes, long avgComments,
        BigDecimal engagementRate) {

    public static final int POSTS = 12;

    public static SnapshotNumbers of(Reading reading) {
        List<Post> posts = reading.posts() == null ? List.of()
                : reading.posts().subList(0, Math.min(POSTS, reading.posts().size()));
        long followers = Math.max(0, reading.followers());
        int count = posts.size();
        long views = posts.stream().mapToLong(Post::views).sum();
        long likes = posts.stream().mapToLong(Post::likes).sum();
        long comments = posts.stream().mapToLong(Post::comments).sum();
        return new SnapshotNumbers(followers, count, mean(views, count), mean(likes, count), mean(comments, count),
                engagementRate(followers, posts));
    }

    /** Zero for an account with no followers or no posts. */
    public static BigDecimal engagementRate(long followers, List<Post> posts) {
        List<Post> last = posts.subList(0, Math.min(POSTS, posts.size()));
        if (followers <= 0 || last.isEmpty()) {
            return BigDecimal.ZERO.setScale(1);
        }
        long interactions = last.stream().mapToLong(post -> post.likes() + post.comments()).sum();
        return BigDecimal.valueOf(interactions)
                .multiply(BigDecimal.valueOf(100))
                .divide(BigDecimal.valueOf((long) last.size() * followers), 1, RoundingMode.HALF_UP);
    }

    private static long mean(long sum, int count) {
        return count == 0 ? 0 : Math.round((double) sum / count);
    }
}
