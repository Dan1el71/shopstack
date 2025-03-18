package com.shopstack.model;

import com.shopstack.model.base.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * One use of a promotion by an order. The unique order id makes redemption
 * recording idempotent and lets the checkout service enforce usage limits while
 * holding a lock on the promotion row.
 */
@AllArgsConstructor
@NoArgsConstructor
@Getter
@Setter
@Entity(name = "promotion_redemptions")
@Table(name = "promotion_redemptions", uniqueConstraints = {
        @UniqueConstraint(name = "uk_promotion_redemptions_order", columnNames = "order_id")
}, indexes = {
        @Index(name = "idx_promotion_redemptions_promotion", columnList = "promotion_id"),
        @Index(name = "idx_promotion_redemptions_user", columnList = "user_id")
})
public class PromotionRedemption extends BaseEntity {

    /**
     * Promotion that was used.
     */
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "promotion_id", nullable = false)
    private Promotion promotion;

    /**
     * Order that consumed the promotion. Unique per order.
     */
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "order_id", nullable = false, unique = true)
    private Order order;

    /**
     * Buyer that consumed the promotion.
     */
    @Column(name = "user_id", nullable = false)
    private Long userId;

    /**
     * Code snapshot, so renaming a promotion does not rewrite history.
     */
    @Column(nullable = false, length = 64)
    private String code;

    /**
     * Discount granted in euro.
     */
    @Column(name = "discount_amount", nullable = false, precision = 19, scale = 2)
    private BigDecimal discountAmount;

    /**
     * When the code was redeemed.
     */
    @Column(name = "redeemed_at", nullable = false)
    private LocalDateTime redeemedAt = LocalDateTime.now();
}
