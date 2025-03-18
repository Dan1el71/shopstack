package com.shopstack.kafka.events;

import com.shopstack.utils.PaymentStatus;

/**
 * Payment outcome exchanged on the {@code payment.result} topic.
 *
 * @param eventId is the stable domain event id used to deduplicate deliveries.
 * @param orderId is the order's ID.
 * @param paymentId is the payment's ID.
 * @param status is the payment's status.
 * @param errorMessage is the error message if payment failed.
 */
public record PaymentResultEvent(
        String eventId,
        Long orderId,
        Long paymentId,
        PaymentStatus status,
        String errorMessage
) {}
