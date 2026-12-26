package iq.wasla.common.security;

import java.time.Clock;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.stereotype.Component;

/**
 * Accounts whose access tokens stop working before they expire (a deleted account). Kept in
 * memory like the rate limiter, since Wasla runs as one API instance; the accounts module fills it
 * again at start-up with the accounts deleted within one token lifetime.
 */
@Component
public class RevokedAccounts {

    private final Map<UUID, Instant> until = new ConcurrentHashMap<>();
    private final WaslaSecurityProperties properties;
    private final Clock clock;

    RevokedAccounts(WaslaSecurityProperties properties, Clock clock) {
        this.properties = properties;
        this.clock = clock;
    }

    /** No token issued to this account before now is accepted again. */
    public void revoke(UUID userId) {
        Instant now = clock.instant();
        until.values().removeIf(end -> end.isBefore(now));
        until.put(userId, now.plus(properties.accessTokenTtl()));
    }

    public boolean isRevoked(String subject) {
        try {
            return subject != null && until.containsKey(UUID.fromString(subject));
        } catch (IllegalArgumentException e) {
            return false;
        }
    }
}
