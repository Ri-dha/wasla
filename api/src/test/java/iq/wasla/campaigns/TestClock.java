package iq.wasla.campaigns;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

/** The API's clock for a test: the real time until a test sets a moment in Baghdad. */
final class TestClock extends Clock {

    private static volatile Instant fixed;

    static void setBaghdad(String localTime) {
        fixed = LocalDateTime.parse(localTime).atZone(CampaignRules.BAGHDAD).toInstant();
    }

    static void reset() {
        fixed = null;
    }

    @Override
    public Instant instant() {
        Instant now = fixed;
        return now == null ? Instant.now() : now;
    }

    @Override
    public ZoneId getZone() {
        return ZoneOffset.UTC;
    }

    @Override
    public Clock withZone(ZoneId zone) {
        return Clock.fixed(instant(), zone);
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class Config {

        @Bean
        @Primary
        Clock testClock() {
            return new TestClock();
        }
    }
}
