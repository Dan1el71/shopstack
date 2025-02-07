package com.shopstack.repositories;

import com.shopstack.model.PromotionRedemption;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

/**
 * Recorded promotion redemptions, used to enforce total and per-user limits.
 */
@Repository
public interface PromotionRedemptionRepository extends JpaRepository<PromotionRedemption, Long> {

    /**
     * Counts every redemption of a promotion.
     *
     * @param promotionId promotion id.
     * @return number of recorded redemptions.
     */
    long countByPromotionId(Long promotionId);

    /**
     * Counts the redemptions of a promotion by one buyer.
     *
     * @param promotionId promotion id.
     * @param userId      buyer id.
     * @return number of redemptions by that buyer.
     */
    long countByPromotionIdAndUserId(Long promotionId, Long userId);

    /**
     * Returns whether an order already recorded its redemption. Checkout is
     * idempotent before this point, but the check keeps the recorder safe to
     * call twice if the flow is reused internally.
     *
     * @param orderId order id.
     * @return true when the redemption already exists.
     */
    boolean existsByOrderId(Long orderId);
}
