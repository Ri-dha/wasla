package iq.wasla.profiles;

import java.util.List;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** FR-05, PRD A4: the signed-in creator's rate card. */
@RestController
@RequestMapping("/api/v1/me/rate-cards")
class CreatorRateCardController {

    private final CreatorRateCardService service;

    CreatorRateCardController(CreatorRateCardService service) {
        this.service = service;
    }

    @GetMapping
    List<CreatorRateCardView> list() {
        return service.list();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    CreatorRateCardView add(@RequestBody(required = false) CreatorRateCardRequest body) {
        return service.add(body);
    }

    @PutMapping("/{id}")
    CreatorRateCardView update(@PathVariable String id, @RequestBody(required = false) CreatorRateCardRequest body) {
        return service.update(rateId(id), body);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void remove(@PathVariable String id) {
        service.remove(rateId(id));
    }

    private static UUID rateId(String id) {
        return CreatorProfileService.parseId(id).orElseThrow(CreatorRateCardService::notFound);
    }
}
