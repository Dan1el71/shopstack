package com.shopstack.kafka.events;

import java.math.BigDecimal;

/**
 * Refund request emitted on the {@code refund.requested} topic when a return is
 * approved.
 *
 * @param eventId        stable event id for inbox deduplication.
 * @param returnId       return aggregate id.
 * @param orderId        order being refunded.
 * @param amount         amount to refund, computed by the core service.
 * @param currency       ISO 4217 currency.
 * @param idempotencyKey Stripe idempotency key; one per return.
 */
public record ReturnRefundRequestedEvent(
        String eventId,
        Long returnId,
        Long orderId,
        BigDecimal amount,
        String currency,
        String idempotencyKey
) {
}
