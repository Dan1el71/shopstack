package com.shopstack.model;

import com.shopstack.model.base.BaseEntity;
import com.shopstack.utils.PromotionType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * Discount code that can be applied once to an order.
 *
 * <p>The checkout service is the only authority: the browser sends a code, and
 * the server validates its validity window, minimum amount and redemption
 * limits before calculating the discount from persisted prices.</p>
 */
@AllArgsConstructor
@NoArgsConstructor
@Getter
@Setter
@Entity(name = "promotions")
@Table(name = "promotions", indexes = {
        @Index(name = "idx_promotions_active_window", columnList = "active,valid_from,valid_until")
})
public class Promotion extends BaseEntity {

    /**
     * Normalized (upper-case) coupon code.
     */
    @Column(nullable = false, unique = true, length = 64)
    private String code;

    /**
     * Percentage or fixed discount.
     */
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private PromotionType type;

    /**
     * Percentage (for {@link PromotionType#PERCENTAGE}) or euro amount (for
     * {@link PromotionType#FIXED}).
     */
    @Column(nullable = false, precision = 19, scale = 2)
    private BigDecimal value;

    /**
     * Minimum order amount, tax included, required to use the code.
     */
    @Column(name = "minimum_order_amount", nullable = false, precision = 19, scale = 2)
    private BigDecimal minimumOrderAmount = BigDecimal.ZERO;

    /**
     * Start of the validity window. Null means no lower bound.
     */
    @Column(name = "valid_from")
    private LocalDateTime validFrom;

    /**
     * End of the validity window. Null means no upper bound.
     */
    @Column(name = "valid_until")
    private LocalDateTime validUntil;

    /**
     * Total number of redemptions allowed. Null means unlimited.
     */
    @Column(name = "max_redemptions")
    private Integer maxRedemptions;

    /**
     * Redemptions allowed per user. Null means unlimited.
     */
    @Column(name = "max_redemptions_per_user")
    private Integer maxRedemptionsPerUser;

    /**
     * Whether the code accepts new redemptions.
     */
    @Column(nullable = false)
    private boolean active = true;

    /**
     * Optimistic locking version.
     */
    @Version
    @Column(nullable = false)
    private Long version;
}
