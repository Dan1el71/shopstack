package com.shopstack.kafka;

import com.shopstack.kafka.events.ReturnRefundRequestedEvent;
import com.shopstack.service.RefundService;
import lombok.RequiredArgsConstructor;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

/**
 * Consumes refund requests produced by the core service.
 */
@Component
@RequiredArgsConstructor
public class RefundEventListener {

    private final RefundService refundService;

    @KafkaListener(topics = "refund.requested", groupId = "payment-service")
    public void onRefundRequested(ReturnRefundRequestedEvent event) {
        refundService.processRefund(event);
    }
}
