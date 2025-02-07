package com.shopstack.services.interfaces;

import com.shopstack.model.dto.PaginatedDTO;
import com.shopstack.model.dto.PromotionDTO;
import com.shopstack.model.dto.PromotionRequestDTO;

import java.math.BigDecimal;

/**
 * Validation, pricing and administration of promotions.
 */
public interface PromotionService {

    /**
     * Validates a code against an order amount and returns its discount.
     *
     * @param code        client code; normalized by the service.
     * @param orderAmount goods plus tax, before the discount.
     * @param userId      buyer id, used for the per-user limit.
     * @param lock        true when called from checkout; locks the promotion row
     *                    so concurrent redemptions cannot exceed the limits.
     * @return the validated application.
     */
    PromotionApplication apply(String code, BigDecimal orderAmount, Long userId, boolean lock);

    /**
     * Records a redemption after the order has been persisted.
     *
     * @param application validated application.
     * @param orderId     created order id.
     * @param userId      buyer id.
     */
    void recordRedemption(PromotionApplication application, Long orderId, Long userId);

    /**
     * Creates a promotion (administrator only).
     *
     * @param request promotion configuration.
     * @return the created promotion.
     */
    PromotionDTO create(PromotionRequestDTO request);

    /**
     * Updates a promotion (administrator only).
     *
     * @param promotionId promotion id.
     * @param request     new configuration.
     * @return the updated promotion.
     */
    PromotionDTO update(Long promotionId, PromotionRequestDTO request);

    /**
     * Lists promotions for administrators.
     *
     * @param page page number.
     * @param size page size.
     * @return paginated promotions.
     */
    PaginatedDTO<PromotionDTO> list(int page, int size);

    /**
     * Reads one promotion.
     *
     * @param promotionId promotion id.
     * @return the promotion.
     */
    PromotionDTO get(Long promotionId);

    /**
     * A validated discount.
     *
     * @param promotionId   promotion id.
     * @param code          normalized code.
     * @param discountAmount discount in euro.
     * @param finalAmount   order amount after the discount.
     */
    record PromotionApplication(Long promotionId, String code,
                                BigDecimal discountAmount, BigDecimal finalAmount) {
    }
}
