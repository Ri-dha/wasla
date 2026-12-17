package iq.wasla.profiles;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import iq.wasla.common.security.CurrentUser;
import iq.wasla.common.web.ApiException;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/** FR-05: the signed-in creator's rate card, one starting price per platform and format. */
@Service
class CreatorRateCardService {

    static final long MAX_PRICE = 1_000_000_000L;
    static final int MAX_QUANTITY = 20;

    /** The formats each platform has, as the website offers them. */
    static final Map<Platform, Set<DeliverableFormat>> FORMATS = Map.of(
            Platform.INSTAGRAM, Set.of(DeliverableFormat.REEL, DeliverableFormat.STORY, DeliverableFormat.POST),
            Platform.TIKTOK, Set.of(DeliverableFormat.VIDEO),
            Platform.YOUTUBE, Set.of(DeliverableFormat.VIDEO));

    private final CreatorProfileRepository profiles;
    private final CreatorRateCardRepository rates;
    private final TransactionTemplate tx;

    CreatorRateCardService(CreatorProfileRepository profiles, CreatorRateCardRepository rates, TransactionTemplate tx) {
        this.profiles = profiles;
        this.rates = rates;
        this.tx = tx;
    }

    private record Checked(Platform platform, DeliverableFormat format, long price, Integer quantity) {
    }

    List<CreatorRateCardView> list() {
        return tx.execute(s -> rates.findByCreatorProfileIdOrderByCreatedAtAscIdAsc(myProfileId()).stream()
                .map(CreatorRateCardView::of).toList());
    }

    CreatorRateCardView add(CreatorRateCardRequest request) {
        Checked checked = check(request);
        try {
            return tx.execute(s -> {
                UUID profileId = myProfileId();
                if (rates.existsByCreatorProfileIdAndPlatformAndFormat(profileId, checked.platform(), checked.format())) {
                    throw duplicate();
                }
                return CreatorRateCardView.of(rates.saveAndFlush(new CreatorRateCard(profileId, checked.platform(),
                        checked.format(), checked.price(), checked.quantity() == null ? 1 : checked.quantity())));
            });
        } catch (DataIntegrityViolationException e) {
            throw duplicate();
        }
    }

    CreatorRateCardView update(UUID id, CreatorRateCardRequest request) {
        Checked checked = check(request);
        try {
            return tx.execute(s -> {
                CreatorRateCard rate = mine(id);
                if (rates.existsByCreatorProfileIdAndPlatformAndFormatAndIdNot(rate.getCreatorProfileId(),
                        checked.platform(), checked.format(), id)) {
                    throw duplicate();
                }
                rate.change(checked.platform(), checked.format(), checked.price(),
                        checked.quantity() == null ? rate.getQuantity() : checked.quantity());
                return CreatorRateCardView.of(rates.saveAndFlush(rate));
            });
        } catch (DataIntegrityViolationException e) {
            throw duplicate();
        }
    }

    void remove(UUID id) {
        tx.executeWithoutResult(s -> rates.delete(mine(id)));
    }

    private UUID myProfileId() {
        return profiles.findByUserId(CurrentUser.id()).orElseThrow(CreatorProfileService::notFound).getId();
    }

    private CreatorRateCard mine(UUID id) {
        return rates.findByIdAndCreatorProfileId(id, myProfileId()).orElseThrow(CreatorRateCardService::notFound);
    }

    private static Checked check(CreatorRateCardRequest request) {
        if (request == null) {
            throw ApiException.invalidField("platform", "Choose a platform");
        }
        Platform platform = Platform.parse(request.platform())
                .orElseThrow(() -> ApiException.invalidField("platform", "Choose Instagram, TikTok or YouTube"));
        DeliverableFormat format = DeliverableFormat.parse(request.format())
                .filter(FORMATS.get(platform)::contains)
                .orElseThrow(() -> ApiException.invalidField("format", "Choose a format this platform has"));
        BigDecimal price = request.price();
        if (price == null || price.signum() <= 0 || price.stripTrailingZeros().scale() > 0
                || price.compareTo(BigDecimal.valueOf(MAX_PRICE)) > 0) {
            throw ApiException.invalidField("price", "Enter a price in whole dinars, up to 1,000,000,000");
        }
        Integer quantity = request.quantity();
        if (quantity != null && (quantity < 1 || quantity > MAX_QUANTITY)) {
            throw ApiException.invalidField("quantity", "Enter a quantity from 1 to 20");
        }
        return new Checked(platform, format, price.longValueExact(), quantity);
    }

    private static ApiException duplicate() {
        return ApiException.invalidField("format", "You already have a rate for this platform and format");
    }

    static ApiException notFound() {
        return new ApiException(HttpStatus.NOT_FOUND, "rate_card_not_found", "Rate not found");
    }
}
