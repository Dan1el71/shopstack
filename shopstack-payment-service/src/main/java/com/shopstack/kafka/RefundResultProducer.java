package com.shopstack.kafka;

import com.shopstack.kafka.events.RefundResultEvent;
import com.shopstack.outbox.OutboxService;
import com.shopstack.utils.PaymentStatus;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.UUID;

/**
 * Publishes refund outcomes through the transactional outbox.
 */
@Component
@RequiredArgsConstructor
public class RefundResultProducer {

    private final OutboxService outboxService;

    /**
     * Emits one refund result.
     *
     * @param returnId    return id.
     * @param orderId     order id.
     * @param status      result status.
     * @param errorMessage failure detail.
     */
    public void send(Long returnId, Long orderId, PaymentStatus status, String errorMessage) {
        RefundResultEvent event = new RefundResultEvent(
                UUID.randomUUID().toString(), returnId, orderId, status, errorMessage);
        outboxService.enqueue(event.eventId(), "refund.result",
                returnId.toString(), event);
    }
}
