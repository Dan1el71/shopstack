package com.shopstack.service;

import com.shopstack.kafka.events.ReturnRefundRequestedEvent;

/**
 * Issues Stripe refunds for approved returns.
 */
public interface RefundService {

    /**
     * Processes one refund request idempotently.
     *
     * @param event refund request event.
     */
    void processRefund(ReturnRefundRequestedEvent event);
}
