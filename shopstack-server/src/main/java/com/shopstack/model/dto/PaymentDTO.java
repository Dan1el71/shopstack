package com.shopstack.model.dto;

import jakarta.validation.constraints.NotNull;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;

/**
 * Order DTO.
 */
@Getter
@Setter
public class PaymentDTO {

    /**
     * Payment's order ID.
     */
    @NotNull(message = "order_is_required")
    private Long orderId;

    /**
     * Total amount of the payment.
     */
    @NotNull(message = "amount_is_required")
    private BigDecimal amount;

    /**
     * Payment's stripe token.
     */
    @NotNull(message = "stripe_token_is_required")
    private String stripeToken;
}
