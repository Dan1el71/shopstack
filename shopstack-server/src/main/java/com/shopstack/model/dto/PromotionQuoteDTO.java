package com.shopstack.model.dto;

import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;

/**
 * Result of validating a coupon against the current cart. It is a quote: the
 * checkout recomputes every amount inside its own transaction.
 */
@Getter
@Setter
public class PromotionQuoteDTO {

    private String code;
    private BigDecimal subtotalAmount;
    private BigDecimal taxAmount;
    private BigDecimal discountAmount;
    private BigDecimal totalAmount;
    private String currency;
}
