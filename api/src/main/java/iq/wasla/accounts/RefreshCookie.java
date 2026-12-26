package iq.wasla.accounts;

import java.time.Duration;

import jakarta.servlet.http.HttpServletResponse;

import iq.wasla.common.security.WaslaSecurityProperties;

import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Component;

/** The refresh token's cookie: HttpOnly, SameSite=Strict and sent only to /api/v1/auth. */
@Component
class RefreshCookie {

    static final String NAME = "wasla_refresh";
    private static final String PATH = "/api/v1/auth";

    private final WaslaSecurityProperties properties;

    RefreshCookie(WaslaSecurityProperties properties) {
        this.properties = properties;
    }

    void set(HttpServletResponse response, String refreshToken) {
        response.addHeader(HttpHeaders.SET_COOKIE, cookie(refreshToken, properties.refreshTokenTtl()));
    }

    void clear(HttpServletResponse response) {
        response.addHeader(HttpHeaders.SET_COOKIE, cookie("", Duration.ZERO));
    }

    private String cookie(String value, Duration maxAge) {
        return ResponseCookie.from(NAME, value)
                .httpOnly(true)
                .secure(properties.secureCookies())
                .sameSite("Strict")
                .path(PATH)
                .maxAge(maxAge)
                .build()
                .toString();
    }
}
