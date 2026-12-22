package iq.wasla.profiles;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import iq.wasla.common.security.CurrentUser;

import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/** PRD S3: the signed-in brand's saved creators. A brand still in review may save. */
@Service
class SavedCreatorService {

    private final SavedCreators saved;
    private final BrandProfileRepository brandProfiles;
    private final CreatorProfileRepository creatorProfiles;
    private final CreatorProfileService creators;
    private final TransactionTemplate tx;

    SavedCreatorService(SavedCreators saved, BrandProfileRepository brandProfiles, CreatorProfileRepository creatorProfiles,
            CreatorProfileService creators, TransactionTemplate tx) {
        this.saved = saved;
        this.brandProfiles = brandProfiles;
        this.creatorProfiles = creatorProfiles;
        this.creators = creators;
        this.tx = tx;
    }

    /** Saving twice is the same as saving once. A creator the brand cannot see answers as unknown. */
    void save(UUID creatorProfileId) {
        UUID userId = CurrentUser.id();
        tx.executeWithoutResult(s -> {
            UUID brandProfileId = myBrandProfileId(userId);
            if (!creatorProfiles.existsById(creatorProfileId)) {
                throw CreatorProfileService.notFound();
            }
            saved.add(brandProfileId, creatorProfileId);
        });
    }

    void unsave(UUID creatorProfileId) {
        UUID userId = CurrentUser.id();
        tx.executeWithoutResult(s -> saved.remove(myBrandProfileId(userId), creatorProfileId));
    }

    /** Newest saved first; a creator who is no longer active and approved is left out. */
    List<CreatorCardView> list() {
        UUID userId = CurrentUser.id();
        List<UUID> ids = tx.execute(s -> saved.of(myBrandProfileId(userId)));
        Map<UUID, CreatorCardView> cards = creators.cards(ids);
        return ids.stream().map(cards::get).filter(Objects::nonNull).toList();
    }

    private UUID myBrandProfileId(UUID userId) {
        return brandProfiles.findByUserId(userId).map(BrandProfile::getId).orElseThrow(CreatorProfileService::notFound);
    }
}
