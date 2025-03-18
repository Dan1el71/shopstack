package com.shopstack.kafka;

import com.shopstack.inbox.InboxEvent;
import com.shopstack.inbox.InboxEventRepository;
import com.shopstack.kafka.events.RefundResultEvent;
import com.shopstack.services.interfaces.OrderReturnService;
import com.shopstack.utils.PaymentStatus;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Consumes refund outcomes from the payment service. The inbox makes duplicate
 * deliveries inert, and a failed refund leaves the return {@code APPROVED} with
 * the error recorded for operator reconciliation.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class RefundResultListener {

    private final InboxEventRepository inboxEventRepository;
    private final OrderReturnService orderReturnService;

    /**
     * Applies one refund result.
     *
     * @param event refund result event.
     */
    @KafkaListener(topics = "refund.result", groupId = "main-server")
    @Transactional
    public void onRefundResult(RefundResultEvent event) {
        String eventId = event.eventId() != null
                ? event.eventId()
                : "refund-result:" + event.returnId() + ":" + event.status();
        if (inboxEventRepository.existsById(eventId)) {
            log.info("Ignoring duplicate refund result event {}", eventId);
            return;
        }
        inboxEventRepository.saveAndFlush(new InboxEvent(eventId, "refund.result"));

        if (event.status() == PaymentStatus.SUCCEEDED) {
            orderReturnService.applyRefundResult(event.returnId(), true, null);
        } else if (event.status() == PaymentStatus.FAILED) {
            orderReturnService.applyRefundResult(event.returnId(), false, event.errorMessage());
        } else {
            log.info("Refund for return {} is still pending at Stripe", event.returnId());
        }
    }
}
