package com.shopstack.kafka.events;

import java.math.BigDecimal;

/**
 * Event sent to the {@code payment.requested} topic.
 *
 * <p>Contract shared by the core (producer) and payment (consumer) services. Add
 * fields only in a backwards-compatible way; both services must be deployed
 * together otherwise.</p>
 *
 * @param eventId is the stable domain event id used to deduplicate deliveries.
 * @param paymentId is the payment's ID from main server.
 * @param orderId is the order's ID from main server.
 * @param amount is the amount of the payment.
 * @param currency is the ISO 4217 currency charged to the customer.
 * @param stripeToken is the stripe token.
 * @param idempotencyKey is the key used to deduplicate the payment request.
 */
public record PaymentRequestedEvent(
        String eventId,
        Long paymentId,
        Long orderId,
        BigDecimal amount,
        String currency,
        String stripeToken,
        String idempotencyKey
) {}
