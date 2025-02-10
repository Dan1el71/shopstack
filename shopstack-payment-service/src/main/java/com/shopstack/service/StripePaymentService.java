package com.shopstack.service;

import com.stripe.exception.StripeException;
import com.shopstack.model.stripe.StripePaymentResult;
import com.shopstack.model.stripe.StripeRefundResult;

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

    /**
     * Refunds part or all of a PaymentIntent.
     *
     * @param amount          amount to refund.
     * @param currency        ISO 4217 currency.
     * @param paymentIntentId Stripe PaymentIntent id.
     * @param idempotencyKey  stable key per return.
     * @param returnId        return id stored in the refund metadata.
     * @return the Stripe refund result.
     * @throws StripeException when Stripe rejects or cannot be reached.
     */
    StripeRefundResult refund(BigDecimal amount, String currency, String paymentIntentId,
                              String idempotencyKey, Long returnId) throws StripeException;
}
