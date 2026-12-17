package iq.wasla.profiles;

import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;

import iq.wasla.common.persistence.BaseEntity;

/** One starting price of a creator: a platform, a format, whole IQD, and how many pieces it covers. */
@Entity
@Table(name = "rate_cards")
public class CreatorRateCard extends BaseEntity {

    @Column(name = "creator_profile_id", nullable = false, updatable = false)
    private UUID creatorProfileId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Platform platform;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private DeliverableFormat format;

    @Column(nullable = false)
    private long price;

    @Column(nullable = false)
    private int quantity;

    protected CreatorRateCard() {
    }

    public CreatorRateCard(UUID creatorProfileId, Platform platform, DeliverableFormat format, long price, int quantity) {
        this.creatorProfileId = creatorProfileId;
        change(platform, format, price, quantity);
    }

    public void change(Platform platform, DeliverableFormat format, long price, int quantity) {
        this.platform = platform;
        this.format = format;
        this.price = price;
        this.quantity = quantity;
    }

    public UUID getCreatorProfileId() {
        return creatorProfileId;
    }

    public Platform getPlatform() {
        return platform;
    }

    public DeliverableFormat getFormat() {
        return format;
    }

    public long getPrice() {
        return price;
    }

    public int getQuantity() {
        return quantity;
    }
}
