package com.shopstack.model.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

/**
 * Request for a checkout-accurate coupon quote based on the authenticated
 * user's persisted cart. The client never sends an amount.
 */
@Getter
@Setter
public class PromotionQuoteRequestDTO {

    @NotBlank(message = "promotion_code_required")
    @Size(max = 64, message = "promotion_code_invalid")
    private String code;
}
