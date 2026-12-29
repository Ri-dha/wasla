package iq.wasla.stats;

import java.util.List;
import java.util.UUID;

import iq.wasla.common.web.ApiException;
import iq.wasla.profiles.Platform;
import iq.wasla.stats.SocialAccountViews.AuthorizeView;
import iq.wasla.stats.SocialAccountViews.CallbackRequest;
import iq.wasla.stats.SocialAccountViews.SocialAccountView;

import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Schema;

import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** FR-28, FR-06: the signed-in creator's connected platform accounts. */
@RestController
@PreAuthorize("hasRole('CREATOR')")
class SocialAccountController {

    private final ConnectService service;

    SocialAccountController(ConnectService service) {
        this.service = service;
    }

    @GetMapping("/api/v1/me/social-accounts")
    List<SocialAccountView> mine() {
        return service.mine();
    }

    /** 409 {@code already_connected}, 409 {@code platform_unavailable}. */
    @PostMapping("/api/v1/me/social-accounts/{platform}/connect")
    AuthorizeView connect(@PathVariable @Parameter(schema = @Schema(allowableValues = {"instagram", "tiktok", "youtube"})) String platform) {
        return service.start(platform(platform));
    }

    /** 404 {@code social_account_not_found}, 409 {@code platform_unavailable}. */
    @PostMapping("/api/v1/me/social-accounts/{id}/reconnect")
    AuthorizeView reconnect(@PathVariable String id) {
        return service.startReconnect(accountId(id));
    }

    @DeleteMapping("/api/v1/me/social-accounts/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void disconnect(@PathVariable String id) {
        service.disconnect(accountId(id));
    }

    /**
     * The website calls this when the platform has sent the creator back, with the code and the
     * state from the address. 409 {@code invalid_state} (unknown, used or expired state, or a code
     * the platform refuses), {@code already_connected}, {@code account_taken},
     * {@code account_mismatch} (a reconnect that came back as another account),
     * {@code platform_unavailable}; 503 {@code platform_unavailable} when the platform did not answer.
     */
    @PostMapping("/api/v1/social/callback/{platform}")
    SocialAccountView callback(@PathVariable @Parameter(schema = @Schema(allowableValues = {"instagram", "tiktok", "youtube"})) String platform,
            @RequestBody(required = false) CallbackRequest body) {
        return service.complete(platform(platform), body);
    }

    private static Platform platform(String name) {
        return Platform.parse(name).orElseThrow(() -> ApiException.invalidField("platform", "Choose instagram, tiktok or youtube"));
    }

    private static UUID accountId(String id) {
        try {
            return UUID.fromString(id);
        } catch (IllegalArgumentException e) {
            throw ConnectService.notFound();
        }
    }
}
