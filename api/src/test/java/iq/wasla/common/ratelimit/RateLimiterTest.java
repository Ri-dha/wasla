package iq.wasla.common.ratelimit;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;

import iq.wasla.common.web.ApiException;

import org.junit.jupiter.api.Test;

/** NFR-05. */
class RateLimiterTest {

    private final MutableClock clock = new MutableClock();
    private final RateLimiter limiter = new RateLimiter(clock);

    @Test
    void blocksOnceTheLimitIsReachedAndRecoversAfterTheWindow() {
        for (int i = 0; i < 3; i++) {
            limiter.check("k", 3, Duration.ofMinutes(1));
        }
        assertThatThrownBy(() -> limiter.check("k", 3, Duration.ofMinutes(1)))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("Too many");

        clock.advance(Duration.ofMinutes(1).plusMillis(1));
        assertThatCode(() -> limiter.check("k", 3, Duration.ofMinutes(1))).doesNotThrowAnyException();
    }

    @Test
    void keysAreIndependent() {
        limiter.check("a", 1, Duration.ofMinutes(1));
        assertThatCode(() -> limiter.check("b", 1, Duration.ofMinutes(1))).doesNotThrowAnyException();
    }

    private static final class MutableClock extends Clock {
        private Instant now = Instant.parse("2026-01-01T00:00:00Z");

        void advance(Duration d) {
            now = now.plus(d);
        }

        @Override
        public ZoneOffset getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(java.time.ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }
}
