package iq.wasla.accounts;

import java.time.Duration;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;

import iq.wasla.accounts.AuthDtos.AuthResponse;
import iq.wasla.accounts.AuthDtos.ForgotPasswordRequest;
import iq.wasla.accounts.AuthDtos.LoginRequest;
import iq.wasla.accounts.AuthDtos.ResetPasswordRequest;
import iq.wasla.accounts.AuthDtos.SignupRequest;
import iq.wasla.accounts.AuthDtos.UserView;
import iq.wasla.accounts.AuthDtos.VerifyEmailRequest;
import iq.wasla.common.security.CurrentUser;
import iq.wasla.common.security.WaslaSecurityProperties;
import iq.wasla.common.web.ClientAddressResolver;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseCookie;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/v1/auth")
class AuthController {

    static final String REFRESH_COOKIE = "wasla_refresh";
    private static final String COOKIE_PATH = "/api/v1/auth";

    private final AuthService auth;
    private final WaslaSecurityProperties properties;
    private final ClientAddressResolver clientAddresses;

    AuthController(AuthService auth, WaslaSecurityProperties properties, ClientAddressResolver clientAddresses) {
        this.auth = auth;
        this.properties = properties;
        this.clientAddresses = clientAddresses;
    }

    /**
     * FR-01, FR-02: sign up as a Brand or a Creator with the document the account is reviewed on.
     * Multipart: a JSON part "account" and a file part "document".
     */
    @PostMapping(path = "/signup", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    AuthResponse signup(@Valid @RequestPart("account") SignupRequest account,
            @RequestPart(name = "document", required = false) MultipartFile document,
            HttpServletRequest request, HttpServletResponse response) {
        return respond(auth.signup(account, document, clientAddresses.resolve(request)), response);
    }

    @PostMapping("/login")
    AuthResponse login(@Valid @RequestBody LoginRequest body, HttpServletRequest request, HttpServletResponse response) {
        return respond(auth.login(body, clientAddresses.resolve(request)), response);
    }

    /** Exchanges the refresh cookie for a new access token and a new refresh cookie. */
    @PostMapping("/refresh")
    AuthResponse refresh(@CookieValue(name = REFRESH_COOKIE, required = false) String refreshToken,
            HttpServletResponse response) {
        try {
            return respond(auth.refresh(refreshToken), response);
        } catch (RuntimeException e) {
            clearCookie(response);
            throw e;
        }
    }

    @PostMapping("/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void logout(@CookieValue(name = REFRESH_COOKIE, required = false) String refreshToken, HttpServletResponse response) {
        auth.logout(refreshToken);
        clearCookie(response);
    }

    @PostMapping("/verify-email")
    UserView verifyEmail(@Valid @RequestBody VerifyEmailRequest body) {
        return auth.verifyEmail(body.token());
    }

    @PostMapping("/resend-verification")
    @ResponseStatus(HttpStatus.ACCEPTED)
    void resendVerification() {
        auth.resendVerification(CurrentUser.id());
    }

    /**
     * FR-02: mails a password reset link if the email belongs to an account. The answer is the
     * same 202 with no body either way, so it cannot be used to find out who has an account.
     */
    @PostMapping("/forgot-password")
    @ResponseStatus(HttpStatus.ACCEPTED)
    void forgotPassword(@Valid @RequestBody ForgotPasswordRequest body, HttpServletRequest request) {
        auth.forgotPassword(body.email(), clientAddresses.resolve(request));
    }

    /** FR-02: sets a new password with the token from the reset link and signs out every session. */
    @PostMapping("/reset-password")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void resetPassword(@Valid @RequestBody ResetPasswordRequest body, HttpServletRequest request) {
        auth.resetPassword(body.token(), body.password(), clientAddresses.resolve(request));
    }

    private AuthResponse respond(AuthService.Session session, HttpServletResponse response) {
        response.addHeader(HttpHeaders.SET_COOKIE,
                cookie(session.refreshToken(), properties.refreshTokenTtl()).toString());
        return new AuthResponse(session.accessToken(), session.expiresIn(), session.user());
    }

    private void clearCookie(HttpServletResponse response) {
        response.addHeader(HttpHeaders.SET_COOKIE, cookie("", Duration.ZERO).toString());
    }

    private ResponseCookie cookie(String value, Duration maxAge) {
        return ResponseCookie.from(REFRESH_COOKIE, value)
                .httpOnly(true)
                .secure(properties.secureCookies())
                .sameSite("Strict")
                .path(COOKIE_PATH)
                .maxAge(maxAge)
                .build();
    }
}
