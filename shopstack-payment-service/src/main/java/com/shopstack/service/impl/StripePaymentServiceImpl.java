package com.shopstack.service.impl;

import com.stripe.exception.StripeException;
import com.stripe.model.PaymentIntent;
import com.stripe.model.Refund;
import com.stripe.param.PaymentIntentCreateParams;
import com.stripe.param.RefundCreateParams;
import com.stripe.net.RequestOptions;
import com.shopstack.model.stripe.StripePaymentResult;
import com.shopstack.model.stripe.StripeRefundResult;
import com.shopstack.service.StripePaymentService;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;

/**
 * Stripe payment service implementation.
 */
@Service
public class StripePaymentServiceImpl implements StripePaymentService {

    /**
     * Processes stripe payment.
     *
     * @param amount is the payment's amount.
     * @param currency is the payment's currency.
     * @param paymentMethodId is the stripe payment method ID.
     * @param idempotencyKey is the key Stripe uses to deduplicate retries.
     * @param paymentId is the server payment ID stored in the intent metadata.
     * @param orderId is the server order ID stored in the intent metadata.
     *
     * @return the Stripe payment result.
     *
     * @throws StripeException if payment fails.
     */
    public StripePaymentResult charge(
            BigDecimal amount,
            String currency,
            String paymentMethodId,
            String idempotencyKey,
            Long paymentId,
            Long orderId) throws StripeException {

        PaymentIntentCreateParams params =
            PaymentIntentCreateParams.builder()
                .setAmount(amount.multiply(BigDecimal.valueOf(100)).longValue())
                .setCurrency(currency)
                .setPaymentMethod(paymentMethodId)
                .setConfirm(true)
                .putMetadata("paymentId", String.valueOf(paymentId))
                .putMetadata("orderId", String.valueOf(orderId))
                .setAutomaticPaymentMethods(
                    PaymentIntentCreateParams.AutomaticPaymentMethods.builder()
                        .setEnabled(true)
                        .setAllowRedirects(
                            PaymentIntentCreateParams.AutomaticPaymentMethods.AllowRedirects.NEVER
                        )
                        .build()
                )
                .build();

        RequestOptions requestOptions = RequestOptions.builder()
            .setIdempotencyKey(idempotencyKey)
            .build();
        PaymentIntent intent = PaymentIntent.create(params, requestOptions);

        return new StripePaymentResult(intent.getId(), intent.getStatus());
    }

    /**
     * Refunds an existing PaymentIntent with a stable idempotency key.
     *
     * @param amount          amount to refund.
     * @param currency        ISO 4217 currency.
     * @param paymentIntentId Stripe PaymentIntent id.
     * @param idempotencyKey  stable key per return.
     * @param returnId        return id stored in the refund metadata.
     * @return the Stripe refund result.
     * @throws StripeException when Stripe rejects or cannot be reached.
     */
    @Override
    public StripeRefundResult refund(BigDecimal amount, String currency, String paymentIntentId,
                                     String idempotencyKey, Long returnId) throws StripeException {
        RefundCreateParams params = RefundCreateParams.builder()
                .setPaymentIntent(paymentIntentId)
                .setAmount(amount.multiply(BigDecimal.valueOf(100)).longValue())
                .setCurrency(currency)
                .setReason(RefundCreateParams.Reason.REQUESTED_BY_CUSTOMER)
                .putMetadata("returnId", String.valueOf(returnId))
                .build();

        RequestOptions requestOptions = RequestOptions.builder()
                .setIdempotencyKey(idempotencyKey)
                .build();
        Refund refund = Refund.create(params, requestOptions);

        return new StripeRefundResult(refund.getId(), refund.getStatus());
    }
}
