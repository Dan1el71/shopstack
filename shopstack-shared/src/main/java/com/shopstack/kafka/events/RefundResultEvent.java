package com.shopstack.kafka.events;

import com.shopstack.utils.PaymentStatus;

/**
 * Refund outcome exchanged on the {@code refund.result} topic.
 *
 * @param eventId      stable event id for inbox deduplication.
 * @param returnId     return aggregate id.
 * @param orderId      order id.
 * @param status       SUCCEEDED, FAILED or PENDING.
 * @param errorMessage failure detail when status is FAILED.
 */
public record RefundResultEvent(
        String eventId,
        Long returnId,
        Long orderId,
        PaymentStatus status,
        String errorMessage
) {
}
