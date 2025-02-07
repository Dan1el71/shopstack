package com.shopstack.kafka;

import com.shopstack.kafka.events.ReturnRefundRequestedEvent;
import com.shopstack.model.OrderReturn;
import com.shopstack.outbox.OutboxService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.UUID;

/**
 * Enqueues refund events through the transactional outbox. The return approval
 * and the event commit together, so a crash cannot approve a return without
 * requesting its refund (or vice versa).
 */
@Service
@RequiredArgsConstructor
public class ReturnEventProducer {

    private final OutboxService outboxService;

    /**
     * Requests the Stripe refund for an approved return.
     *
     * @param orderReturn approved return.
     */
    public void sendRefundRequested(OrderReturn orderReturn) {
        ReturnRefundRequestedEvent event = new ReturnRefundRequestedEvent(
                UUID.randomUUID().toString(),
                orderReturn.getId(),
                orderReturn.getOrder().getId(),
                orderReturn.getRefundAmount(),
                orderReturn.getCurrency(),
                "return-refund-" + orderReturn.getId()
        );
        outboxService.enqueue(event.eventId(), "refund.requested",
                orderReturn.getId().toString(), event);
    }
}
