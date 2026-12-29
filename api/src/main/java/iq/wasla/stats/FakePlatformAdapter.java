package iq.wasla.stats;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

import iq.wasla.campaigns.CampaignRules;
import iq.wasla.profiles.Platform;

/**
 * A platform that exists only in development and tests (THE-24 ST-03): it stands in for
 * Instagram, TikTok or YouTube until their adapters are built. Its sign-in is a page of the
 * website that offers sample accounts; its numbers follow from the account's name and the day, so
 * they are the same on every run and move a little from one day to the next.
 *
 * <p>An account whose name starts with {@code revoked} loses its token at the first sync after it
 * was connected; one that starts with {@code flaky} answers every later sync with a temporary
 * failure. TikTok shares no audience split, as the real one does not.
 */
public final class FakePlatformAdapter implements PlatformAdapter {

    public enum Behaviour { OK, TOKEN_REFUSED, TEMPORARY_FAILURE }

    /** {@code key} is what the sign-in page sends back in the code. */
    public record Sample(String key, Behaviour behaviour) {
    }

    public static final List<Sample> SAMPLES = List.of(
            new Sample("noor.styles", Behaviour.OK),
            new Sample("ali.eats", Behaviour.OK),
            new Sample("revoked.account", Behaviour.TOKEN_REFUSED),
            new Sample("flaky.account", Behaviour.TEMPORARY_FAILURE));

    static final String SIGN_IN_PATH = "/dev/platform-sign-in";

    private static final Pattern KEY = Pattern.compile("[a-z0-9][a-z0-9._-]{1,29}");
    private static final String CODE = "fake.";
    private static final String ACCESS = "fake-access:";
    private static final String REFRESH = "fake-refresh:";
    private static final String FRESH = ":0";
    private static final String REFRESHED = ":1";

    private final Platform platform;
    private final String webBaseUrl;
    private final Clock clock;

    public FakePlatformAdapter(Platform platform, String webBaseUrl, Clock clock) {
        this.platform = platform;
        this.webBaseUrl = webBaseUrl;
        this.clock = clock;
    }

    @Override
    public Platform platform() {
        return platform;
    }

    @Override
    public String authorizeUrl(String state, String redirectUri) {
        return webBaseUrl + SIGN_IN_PATH + "?platform=" + platform.json() + "&state=" + state;
    }

    /** The code the sign-in page sends back for an account. */
    public static String codeFor(String key) {
        return CODE + key;
    }

    public static Behaviour behaviourOf(String key) {
        return key.startsWith("revoked") ? Behaviour.TOKEN_REFUSED
                : key.startsWith("flaky") ? Behaviour.TEMPORARY_FAILURE : Behaviour.OK;
    }

    public String handleOf(String key) {
        return platform == Platform.YOUTUBE ? key : "@" + key;
    }

    @Override
    public Connection exchange(String code, String redirectUri) {
        if (code == null || !code.startsWith(CODE) || !KEY.matcher(code.substring(CODE.length())).matches()) {
            throw new TokenRefusedException("The fake platform does not know this code");
        }
        String key = code.substring(CODE.length());
        return new Connection(new Tokens(ACCESS + key + FRESH, REFRESH + key, expiry(key)),
                "fake-" + platform.json() + "-" + key, handleOf(key));
    }

    @Override
    public Tokens refresh(Tokens tokens) {
        String refresh = tokens.refreshToken();
        if (refresh == null || !refresh.startsWith(REFRESH) || !KEY.matcher(refresh.substring(REFRESH.length())).matches()) {
            throw new TokenRefusedException("The fake platform does not know this refresh token");
        }
        String key = refresh.substring(REFRESH.length());
        if (behaviourOf(key) == Behaviour.TOKEN_REFUSED) {
            throw new TokenRefusedException("The fake account's access was taken back");
        }
        return new Tokens(ACCESS + key + REFRESHED, refresh, expiry(key));
    }

    @Override
    public Reading fetch(Tokens tokens, String platformAccountId) {
        String access = tokens.accessToken();
        if (access == null || !access.startsWith(ACCESS) || access.length() < ACCESS.length() + 3) {
            throw new TokenRefusedException("The fake platform does not know this access token");
        }
        String key = access.substring(ACCESS.length(), access.length() - 2);
        if (!KEY.matcher(key).matches()) {
            throw new TokenRefusedException("The fake platform does not know this access token");
        }
        if (behaviourOf(key) == Behaviour.TEMPORARY_FAILURE && access.endsWith(REFRESHED)) {
            throw new TemporaryPlatformException("The fake platform is busy");
        }
        return reading(key, CampaignRules.today(clock));
    }

    /** What the sign-in page shows of an account before it is chosen. */
    public long followersToday(String key) {
        return followers(key, CampaignRules.today(clock));
    }

    // The token of an account that misbehaves is already expired, so the next sync must refresh it.
    private Instant expiry(String key) {
        return behaviourOf(key) == Behaviour.OK ? clock.instant().plus(Duration.ofHours(1)) : clock.instant();
    }

    private int seed(String key) {
        return Math.floorMod((platform.json() + ":" + key).hashCode(), 10_000);
    }

    private long followers(String key, LocalDate day) {
        int seed = seed(key);
        long days = Math.max(0, day.toEpochDay() - 20_000);
        return 3_000 + (seed % 120) * 750L + days * (5 + seed % 40);
    }

    private Reading reading(String key, LocalDate day) {
        int seed = seed(key);
        long days = day.toEpochDay();
        long followers = followers(key, day);
        List<Post> posts = new ArrayList<>();
        for (int i = 0; i < 12; i++) {
            double reach = 0.25 + Math.floorMod(seed + days * 7 + i * 13L, 50) / 100.0;
            long views = Math.round(followers * reach * (platform == Platform.TIKTOK ? 2 : 1));
            long likes = Math.round(views * (0.06 + Math.floorMod(seed + days + i, 5) / 100.0));
            posts.add(new Post(views, likes, Math.round(likes * 0.06)));
        }
        if (platform == Platform.TIKTOK) {
            return new Reading(followers, posts, null, null);
        }
        int home = 70 + seed % 15;
        return new Reading(followers, posts,
                List.of(new AudienceShare("IQ", home), new AudienceShare("JO", 6), new AudienceShare("AE", 5),
                        new AudienceShare("other", 100 - home - 11)),
                List.of(new AudienceShare("18-24", 40), new AudienceShare("25-34", 36), new AudienceShare("35-44", 16),
                        new AudienceShare("45+", 8)));
    }
}
