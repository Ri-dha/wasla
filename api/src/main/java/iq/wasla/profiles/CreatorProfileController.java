package iq.wasla.profiles;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** FR-05, PRD A4: the signed-in creator's own profile, and a creator's profile for other signed-in users. */
@RestController
class CreatorProfileController {

    private final CreatorProfileService service;

    CreatorProfileController(CreatorProfileService service) {
        this.service = service;
    }

    @GetMapping("/api/v1/me/creator-profile")
    CreatorProfileView mine() {
        return service.mine();
    }

    @PutMapping("/api/v1/me/creator-profile")
    CreatorProfileView update(@RequestBody(required = false) CreatorProfileRequest body) {
        return service.update(body);
    }

    // 404 for a profile that exists but is not visible to the caller, so ids cannot be probed.
    @GetMapping("/api/v1/creators/{id}")
    CreatorProfileView get(@PathVariable String id) {
        return service.get(CreatorProfileService.parseId(id).orElseThrow(CreatorProfileService::notFound));
    }
}
