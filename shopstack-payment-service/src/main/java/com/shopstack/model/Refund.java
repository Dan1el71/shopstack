package com.shopstack.model;

import com.shopstack.model.base.BaseEntity;
import com.shopstack.utils.Currency;
import com.shopstack.utils.PaymentStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;

/**
 * Refund issued for an approved return. The return id is unique, so a redelivered
 * refund request reuses the same row instead of issuing a second Stripe refund.
 */
@AllArgsConstructor
@NoArgsConstructor
@Getter
@Setter
@Entity(name = "refunds")
@Table(name = "refunds")
public class Refund extends BaseEntity {

    /**
     * Core-service return id. Unique per refund.
     */
    @Column(name = "return_id", nullable = false, unique = true)
    private Long returnId;

    /**
     * Order id.
     */
    @Column(name = "order_id", nullable = false)
    private Long orderId;

    /**
     * Local payment id used for the charge.
     */
    @Column(name = "payment_id")
    private Long paymentId;

    /**
     * Stripe refund id.
     */
    @Column(name = "stripe_refund_id")
    private String stripeRefundId;

    /**
     * Refunded amount.
     */
    @Column(nullable = false, precision = 19, scale = 2)
    private BigDecimal amount;

    /**
     * ISO 4217 currency.
     */
    @Column(nullable = false, length = 3)
    private String currency = Currency.EUR;

    /**
     * Refund status.
     */
    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private PaymentStatus status;

    /**
     * Last failure detail.
     */
    @Column(name = "error_message", length = 1024)
    private String errorMessage;
}
