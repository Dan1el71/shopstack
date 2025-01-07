package com.shopstack.model.dto;

import com.shopstack.utils.OrderStatus;
import com.shopstack.utils.PaymentStatus;
import lombok.Data;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * DTO for Order with Payment information.
 */
@Data
public class OrderWithPaymentDTO {
    /**
     * Order ID.
     */
    private Long orderId;

    /**
     * Sum of the line totals, excluding tax.
     */
    private BigDecimal subtotalAmount;

    /**
     * Total tax of the order.
     */
    private BigDecimal taxAmount;

    /**
     * Total amount of the order.
     */
    private BigDecimal totalAmount;

    /**
     * Coupon code applied at checkout, if any.
     */
    private String promotionCode;

    /**
     * Promotion discount included in the total.
     */
    private BigDecimal discountAmount;

    /**
     * ISO 4217 currency code of the order.
     */
    private String currency;

    /**
     * Order status.
     */
    private OrderStatus orderStatus;

    /**
     * Order creation date.
     */
    private Instant createdAt;

    /**
     * Payment ID.
     */
    private Long paymentId;

    /**
     * Payment amount.
     */
    private BigDecimal paymentAmount;

    /**
     * Payment currency.
     */
    private String paymentCurrency;

    /**
     * Payment status.
     */
    private PaymentStatus paymentStatus;

    /**
     * Payment creation date.
     */
    private Instant paymentCreatedAt;
}
