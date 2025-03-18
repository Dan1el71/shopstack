package com.shopstack.service;

import com.stripe.exception.StripeException;
import com.shopstack.model.stripe.StripePaymentResult;

import java.math.BigDecimal;

/**
 * Interface for stripe payment service.
 */
public interface StripePaymentService {

    /**
     * Processes stripe payment.
     *
     * @param amount is the payment's amount.
     * @param currency is the payment's currency.
     * @param paymentMethodId is the stripe payment method ID.
     * @param idempotencyKey is the key Stripe uses to deduplicate retries.
     * @param paymentId is the server payment ID, stored as PaymentIntent metadata
     *                  so a webhook can still be matched when the charge response
     *                  was lost.
     * @param orderId is the server order ID, stored as PaymentIntent metadata.
     *
     * @return The Stripe payment result.
     *
     * @throws StripeException if payment failed.
     */
    StripePaymentResult charge(BigDecimal amount, String currency, String paymentMethodId,
                               String idempotencyKey, Long paymentId, Long orderId)
            throws StripeException;
}
