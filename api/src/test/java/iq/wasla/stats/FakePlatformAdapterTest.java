package iq.wasla.stats;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;

import iq.wasla.profiles.Platform;
import iq.wasla.stats.PlatformAdapter.Connection;
import iq.wasla.stats.PlatformAdapter.PostNotFound;
import iq.wasla.stats.PlatformAdapter.PostNumbers;
import iq.wasla.stats.PlatformAdapter.PostRef;
import iq.wasla.stats.PlatformAdapter.Reading;
import iq.wasla.stats.PlatformAdapter.TemporaryPlatformException;
import iq.wasla.stats.PlatformAdapter.TokenRefusedException;
import iq.wasla.stats.PlatformAdapter.Tokens;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** IF-01: the fake platform answers in the adapter's one shape and fails in its two ways (THE-24 ST-03). */
class FakePlatformAdapterTest {

    private static final Instant NOON = Instant.parse("2027-03-01T09:00:00Z");

    private static FakePlatformAdapter fake(Platform platform, Instant now) {
        return new FakePlatformAdapter(platform, "http://localhost:3000", Clock.fixed(now, ZoneOffset.UTC));
    }

    @Test
    @DisplayName("IF-01: the sign-in address is the website's sample page with the platform and the state")
    void authorizeUrl() {
        assertThat(fake(Platform.INSTAGRAM, NOON).authorizeUrl("abc123", "http://localhost:3000/social/callback/instagram"))
                .isEqualTo("http://localhost:3000/dev/platform-sign-in?platform=instagram&state=abc123");
    }

    @Test
    @DisplayName("IF-01: an account's numbers are the same on every read of a day and move from one day to the next")
    void deterministicNumbers() {
        FakePlatformAdapter today = fake(Platform.INSTAGRAM, NOON);
        Connection connection = today.exchange(FakePlatformAdapter.codeFor("noor.styles"), "");

        Reading first = today.fetch(connection.tokens(), connection.platformAccountId());
        Reading again = today.fetch(connection.tokens(), connection.platformAccountId());
        Reading tomorrow = fake(Platform.INSTAGRAM, NOON.plus(Duration.ofDays(1)))
                .fetch(connection.tokens(), connection.platformAccountId());

        assertThat(connection.handle()).isEqualTo("@noor.styles");
        assertThat(connection.platformAccountId()).isEqualTo("fake-instagram-noor.styles");
        assertThat(again).isEqualTo(first);
        assertThat(first.posts()).hasSize(12);
        assertThat(first.followers()).isPositive();
        assertThat(tomorrow.followers()).isGreaterThan(first.followers());
        assertThat(first.audienceByCountry()).isNotEmpty();
        assertThat(first.audienceByAge()).extracting(PlatformAdapter.AudienceShare::label).containsExactly("18-24", "25-34", "35-44", "45+");
        assertThat(first.audienceByCountry().stream().mapToDouble(share -> share.percent()).sum()).isEqualTo(100);
    }

    @Test
    @DisplayName("IF-01: TikTok shares no audience split")
    void tiktokHasNoDemographics() {
        FakePlatformAdapter tiktok = fake(Platform.TIKTOK, NOON);
        Connection connection = tiktok.exchange(FakePlatformAdapter.codeFor("ali.eats"), "");

        Reading reading = tiktok.fetch(connection.tokens(), connection.platformAccountId());

        assertThat(reading.audienceByCountry()).isNull();
        assertThat(reading.audienceByAge()).isNull();
        assertThat(reading.posts()).hasSize(12);
    }

    @Test
    @DisplayName("IF-01: a code, a refresh token or an access token the platform never gave is refused")
    void unknownValuesAreRefused() {
        FakePlatformAdapter fake = fake(Platform.INSTAGRAM, NOON);

        for (String code : new String[] {null, "", "forged", "fake.", "fake.UPPER", "fake.a b"}) {
            assertThatThrownBy(() -> fake.exchange(code, "")).isInstanceOf(TokenRefusedException.class);
        }
        assertThatThrownBy(() -> fake.refresh(new Tokens("x", "forged", null))).isInstanceOf(TokenRefusedException.class);
        assertThatThrownBy(() -> fake.fetch(new Tokens("forged", null, null), "id")).isInstanceOf(TokenRefusedException.class);
    }

    @Test
    @DisplayName("FR-29: the revoked sample reads once, then its token is expired and its refresh is refused")
    void revokedSample() {
        FakePlatformAdapter fake = fake(Platform.INSTAGRAM, NOON);
        Connection connection = fake.exchange(FakePlatformAdapter.codeFor("revoked.account"), "");

        assertThat(fake.fetch(connection.tokens(), connection.platformAccountId()).followers()).isPositive();
        assertThat(connection.tokens().expiresAt()).isEqualTo(NOON);
        assertThatThrownBy(() -> fake.refresh(connection.tokens())).isInstanceOf(TokenRefusedException.class);
    }

    @Test
    @DisplayName("IF-02: the flaky sample reads once, then every read with a refreshed token fails for a passing reason")
    void flakySample() {
        FakePlatformAdapter fake = fake(Platform.TIKTOK, NOON);
        Connection connection = fake.exchange(FakePlatformAdapter.codeFor("flaky.account"), "");

        assertThat(fake.fetch(connection.tokens(), connection.platformAccountId()).followers()).isPositive();
        Tokens refreshed = fake.refresh(connection.tokens());
        assertThatThrownBy(() -> fake.fetch(refreshed, connection.platformAccountId()))
                .isInstanceOf(TemporaryPlatformException.class);
    }

    @Test
    @DisplayName("IF-01: an ordinary account's token lasts an hour and refreshes into one that still reads")
    void ordinaryRefresh() {
        FakePlatformAdapter fake = fake(Platform.INSTAGRAM, NOON);
        Connection connection = fake.exchange(FakePlatformAdapter.codeFor("ali.eats"), "");

        Tokens refreshed = fake.refresh(connection.tokens());

        assertThat(connection.tokens().expiresAt()).isEqualTo(NOON.plus(Duration.ofHours(1)));
        assertThat(refreshed.accessToken()).isNotEqualTo(connection.tokens().accessToken());
        assertThat(fake.fetch(refreshed, connection.platformAccountId()))
                .isEqualTo(fake.fetch(connection.tokens(), connection.platformAccountId()));
        assertThat(connection.tokens().toString()).doesNotContain("fake-access");
    }

    @Test
    @DisplayName("IF-01, RP-08: a post's numbers follow from its address, grow over its first 7 days and stay as they are after")
    void postNumbersGrowThenFlatten() {
        Instant submitted = NOON;
        Tokens tokens = fake(Platform.INSTAGRAM, NOON).exchange(FakePlatformAdapter.codeFor("noor.styles"), "").tokens();
        PostRef post = new PostRef("https://www.instagram.com/reel/C8abc/", submitted);

        long before = 0;
        for (int day = 0; day <= 7; day++) {
            FakePlatformAdapter then = fake(Platform.INSTAGRAM, submitted.plus(Duration.ofDays(day)));
            PostNumbers numbers = (PostNumbers) then.fetchPost(tokens, "id", post);
            assertThat(numbers).isEqualTo(then.fetchPost(tokens, "id", post));
            assertThat(numbers.postedAt()).isEqualTo(submitted.minus(Duration.ofHours(3)));
            assertThat(numbers.views()).as("day %d", day).isGreaterThan(before);
            assertThat(numbers.likes()).isBetween(1L, numbers.views());
            assertThat(numbers.comments()).isLessThanOrEqualTo(numbers.likes());
            before = numbers.views();
        }
        PostNumbers week = (PostNumbers) fake(Platform.INSTAGRAM, submitted.plus(Duration.ofDays(7))).fetchPost(tokens, "id", post);
        PostNumbers month = (PostNumbers) fake(Platform.INSTAGRAM, submitted.plus(Duration.ofDays(30))).fetchPost(tokens, "id", post);
        assertThat(month).isEqualTo(week);
        PostNumbers other = (PostNumbers) fake(Platform.INSTAGRAM, submitted.plus(Duration.ofDays(30)))
                .fetchPost(tokens, "id", new PostRef("https://www.instagram.com/reel/Zzz999/", submitted));
        assertThat(other.views()).isNotEqualTo(month.views());
    }

    @Test
    @DisplayName("IF-01, RP-08: an address with 'missing' is not found, one with 'days-N' went up N days before it was submitted, and a post read fails as an account read does")
    void postAddressesAndFailures() {
        FakePlatformAdapter fake = fake(Platform.TIKTOK, NOON);
        Tokens tokens = fake.exchange(FakePlatformAdapter.codeFor("ali.eats"), "").tokens();

        assertThat(fake.fetchPost(tokens, "id", new PostRef("https://www.tiktok.com/@ali/video/missing-1", NOON)))
                .isEqualTo(new PostNotFound());
        PostNumbers old = (PostNumbers) fake.fetchPost(tokens, "id", new PostRef("https://www.tiktok.com/@ali/video/days-40", NOON));
        assertThat(old.postedAt()).isEqualTo(NOON.minus(Duration.ofDays(40)));

        PostRef post = new PostRef("https://www.tiktok.com/@ali/video/1", NOON);
        assertThatThrownBy(() -> fake.fetchPost(new Tokens("forged", null, null), "id", post)).isInstanceOf(TokenRefusedException.class);
        Tokens flaky = fake.refresh(fake.exchange(FakePlatformAdapter.codeFor("flaky.account"), "").tokens());
        assertThatThrownBy(() -> fake.fetchPost(flaky, "id", post)).isInstanceOf(TemporaryPlatformException.class);
    }

    @Test
    @DisplayName("IF-01: a platform has one adapter, and a platform without one cannot be connected")
    void registry() {
        PlatformAdapters adapters = new PlatformAdapters(List.of(fake(Platform.INSTAGRAM, NOON)));

        assertThat(adapters.connectable()).containsExactly(Platform.INSTAGRAM);
        assertThat(adapters.simulated(Platform.INSTAGRAM)).isTrue();
        assertThat(adapters.find(Platform.YOUTUBE)).isEmpty();
        assertThat(new PlatformAdapters(List.of()).connectable()).isEmpty();
        assertThatThrownBy(() -> new PlatformAdapters(List.of(fake(Platform.TIKTOK, NOON), fake(Platform.TIKTOK, NOON))))
                .isInstanceOf(IllegalStateException.class);
    }
}
