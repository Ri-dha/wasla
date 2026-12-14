package iq.wasla.common.security;

import java.time.Duration;
import java.util.List;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * @param jwtSecret         HMAC key for access tokens, at least 32 bytes; from WASLA_JWT_SECRET
 * @param accessTokenTtl    lifetime of an access token
 * @param refreshTokenTtl   lifetime of a refresh token (rotated on every use)
 * @param secureCookies     send the refresh cookie with the Secure flag (true behind HTTPS)
 * @param webBaseUrl        public URL of the Next.js site, used in email links
 * @param trustedProxies    CIDR ranges of the proxies in front of the API (reverse proxy, Next.js);
 *                          only they are believed about X-Forwarded-* headers; from WASLA_TRUSTED_PROXIES
 */
@Validated
@ConfigurationProperties("wasla.security")
public record WaslaSecurityProperties(
        @NotBlank @Size(min = 32) String jwtSecret,
        Duration accessTokenTtl,
        Duration refreshTokenTtl,
        boolean secureCookies,
        @NotBlank String webBaseUrl,
        List<String> trustedProxies) {

    public WaslaSecurityProperties {
        if (accessTokenTtl == null) {
            accessTokenTtl = Duration.ofMinutes(15);
        }
        if (refreshTokenTtl == null) {
            refreshTokenTtl = Duration.ofDays(30);
        }
        trustedProxies = trustedProxies == null ? List.of() : List.copyOf(trustedProxies);
    }
}
