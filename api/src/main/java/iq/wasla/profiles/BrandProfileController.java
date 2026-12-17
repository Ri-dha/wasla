package iq.wasla.profiles;

import java.util.UUID;

import jakarta.validation.Valid;

import iq.wasla.common.security.CurrentUser;
import iq.wasla.common.web.ApiException;
import iq.wasla.profiles.BrandProfileDtos.BrandProfileRequest;
import iq.wasla.profiles.BrandProfileDtos.BrandProfileView;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
class BrandProfileController {

    private final BrandProfileService profiles;

    BrandProfileController(BrandProfileService profiles) {
        this.profiles = profiles;
    }

    @GetMapping("/api/v1/me/brand-profile")
    BrandProfileView mine() {
        return profiles.mine(CurrentUser.id());
    }

    @PutMapping("/api/v1/me/brand-profile")
    BrandProfileView update(@Valid @RequestBody BrandProfileRequest request) {
        return profiles.update(CurrentUser.id(), request);
    }

    @GetMapping("/api/v1/brands/{id}")
    BrandProfileView byId(@PathVariable String id, Authentication authentication) {
        UUID profileId;
        try {
            profileId = UUID.fromString(id);
        } catch (IllegalArgumentException e) {
            throw new ApiException(HttpStatus.NOT_FOUND, "profile_not_found", "Profile not found");
        }
        boolean admin = authentication.getAuthorities().stream()
                .anyMatch(a -> "ROLE_ADMIN".equals(a.getAuthority()));
        return profiles.byId(profileId, admin);
    }
}
