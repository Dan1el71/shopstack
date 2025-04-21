package com.shopstack.service;

import com.shopstack.inbox.InboxEvent;
import com.shopstack.inbox.InboxEventRepository;
import com.shopstack.kafka.PaymentResultProducer;
import com.shopstack.model.Payment;
import com.shopstack.repository.PaymentRepository;
import com.shopstack.utils.Currency;
import com.shopstack.utils.PaymentStatus;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;

/**
 * Applies Stripe payment events to the local payment record and notifies the
 * order service. Every Stripe event id is stored in the inbox, so a replay is a
 * no-op even after the payment reached a final state. The intent amount and
 * currency must match the order-backed payment before it can succeed.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class StripeWebhookService {

    private final PaymentRepository paymentRepository;
    private final PaymentResultProducer paymentResultProducer;
    private final InboxEventRepository inboxEventRepository;

    public enum Outcome {
        PROCESSED,
        DUPLICATE,
        UNKNOWN_PAYMENT,
        MISMATCH,
        IGNORED
    }

    @Transactional
    public Outcome handle(String eventId, String eventType, String paymentIntentId,
                          Long amountMinor, String currency, String failureMessage) {
        String inboxId = "stripe:" + eventId;
        if (inboxEventRepository.existsById(inboxId)) {
            log.info("Ignoring already processed Stripe event {}", eventId);
            return Outcome.DUPLICATE;
        }

        Payment payment = paymentRepository.findByStripePaymentId(paymentIntentId).orElse(null);
        if (payment == null) {
            log.warn("Stripe webhook for an unknown payment intent: {}", paymentIntentId);
            return Outcome.UNKNOWN_PAYMENT;
        }

        if (!matchesOrder(payment, amountMinor, currency)) {
            log.error("Stripe event {} does not match payment {} (expected {} {}, got {} {})",
                    eventId, payment.getPaymentId(), payment.getAmount(), payment.getCurrency(),
                    amountMinor, currency);
            return Outcome.MISMATCH;
        }

        inboxEventRepository.saveAndFlush(new InboxEvent(inboxId, eventType));

        if (payment.getStatus() == PaymentStatus.SUCCEEDED || payment.getStatus() == PaymentStatus.FAILED) {
            log.info("Stripe webhook ignored, payment {} is already {}", payment.getPaymentId(), payment.getStatus());
            return Outcome.DUPLICATE;
        }

        if ("payment_intent.succeeded".equals(eventType)) {
            payment.setStatus(PaymentStatus.SUCCEEDED);
            paymentRepository.save(payment);
            paymentResultProducer.sendSucceeded(payment.getOrderId(), payment.getPaymentId());
            log.info("Payment {} marked as succeeded from Stripe webhook", payment.getPaymentId());
            return Outcome.PROCESSED;
        }

        if ("payment_intent.payment_failed".equals(eventType)) {
            payment.setStatus(PaymentStatus.FAILED);
            paymentRepository.save(payment);
            paymentResultProducer.sendFailed(payment.getOrderId(), payment.getPaymentId(),
                    failureMessage != null ? failureMessage : "Payment failed");
            log.info("Payment {} marked as failed from Stripe webhook", payment.getPaymentId());
            return Outcome.PROCESSED;
        }

        return Outcome.IGNORED;
    }

    private boolean matchesOrder(Payment payment, Long amountMinor, String currency) {
        if (amountMinor == null) {
            return true;
        }
        BigDecimal expected = payment.getAmount();
        BigDecimal received = BigDecimal.valueOf(amountMinor).movePointLeft(2);
        if (expected == null || expected.compareTo(received) != 0) {
            return false;
        }
        String expectedCurrency = payment.getCurrency() == null ? Currency.EUR : payment.getCurrency();
        String receivedCurrency = currency == null ? Currency.EUR : currency;
        return expectedCurrency.equalsIgnoreCase(receivedCurrency);
    }
}
