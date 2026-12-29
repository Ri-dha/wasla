package iq.wasla.stats;

import java.time.Duration;
import java.util.List;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * @param tokenKey      the AES key platform tokens are encrypted with, base64 of 32 bytes; from WASLA_TOKEN_KEY
 * @param fakePlatforms platforms served by the fake adapter (instagram, tiktok, youtube); development only
 * @param retryWaits    how long the sync waits before its second and third attempt at an account
 * @param stateTtl      how long a platform sign-in may take before its state expires
 */
@ConfigurationProperties("wasla.stats")
public record StatsProperties(String tokenKey, List<String> fakePlatforms, List<Duration> retryWaits, Duration stateTtl) {

    /** IF-02: a failed read is tried at most this many times in one run. */
    public static final int MAX_ATTEMPTS = 3;

    public StatsProperties {
        fakePlatforms = fakePlatforms == null ? List.of()
                : fakePlatforms.stream().map(String::strip).filter(name -> !name.isEmpty()).toList();
        if (retryWaits == null || retryWaits.isEmpty()) {
            retryWaits = List.of(Duration.ofSeconds(2), Duration.ofSeconds(10));
        }
        if (stateTtl == null) {
            stateTtl = Duration.ofMinutes(10);
        }
    }

    /** The wait after a failed attempt; the last configured wait repeats. */
    Duration waitAfter(int attempt) {
        return retryWaits.get(Math.min(attempt, retryWaits.size()) - 1);
    }
}
