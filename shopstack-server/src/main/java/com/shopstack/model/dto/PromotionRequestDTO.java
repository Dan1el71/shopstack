package com.shopstack.model.dto;

import com.shopstack.utils.PromotionType;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * Administrative create/update payload for a promotion. Type-specific value
 * rules (percentage at most 100, positive fixed amount) are enforced by the
 * service because they depend on {@link #type}.
 */
@Getter
@Setter
public class PromotionRequestDTO {

    /**
     * Coupon code. Stored normalized in upper case.
     */
    @NotBlank(message = "promotion_code_required")
    @Size(min = 3, max = 64, message = "promotion_code_invalid")
    private String code;

    /**
     * Percentage or fixed discount.
     */
    @NotNull(message = "promotion_type_required")
    private PromotionType type;

    /**
     * Discount value.
     */
    @NotNull(message = "promotion_value_required")
    @DecimalMin(value = "0.01", message = "promotion_value_invalid")
    private BigDecimal value;

    /**
     * Minimum order amount, tax included. Defaults to zero.
     */
    @DecimalMin(value = "0.00", message = "promotion_minimum_invalid")
    private BigDecimal minimumOrderAmount = BigDecimal.ZERO;

    /**
     * Optional start of the validity window.
     */
    private LocalDateTime validFrom;

    /**
     * Optional end of the validity window.
     */
    private LocalDateTime validUntil;

    /**
     * Optional total redemption limit.
     */
    @Min(value = 1, message = "promotion_max_redemptions_invalid")
    private Integer maxRedemptions;

    /**
     * Optional per-user redemption limit.
     */
    @Min(value = 1, message = "promotion_max_redemptions_per_user_invalid")
    private Integer maxRedemptionsPerUser;

    /**
     * Whether the code is active. Null keeps the previous value on update and
     * defaults to true on create.
     */
    private Boolean active;
}
