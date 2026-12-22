package iq.wasla.profiles;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** PRD S3: the signed-in brand's saved creators. */
@RestController
@RequestMapping("/api/v1/me/saved-creators")
@PreAuthorize("hasRole('BRAND')")
class SavedCreatorController {

    private final SavedCreatorService service;

    SavedCreatorController(SavedCreatorService service) {
        this.service = service;
    }

    @GetMapping
    List<CreatorCardView> list() {
        return service.list();
    }

    @PutMapping("/{creatorId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void save(@PathVariable String creatorId) {
        service.save(CreatorProfileService.parseId(creatorId).orElseThrow(CreatorProfileService::notFound));
    }

    @DeleteMapping("/{creatorId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void unsave(@PathVariable String creatorId) {
        service.unsave(CreatorProfileService.parseId(creatorId).orElseThrow(CreatorProfileService::notFound));
    }
}
