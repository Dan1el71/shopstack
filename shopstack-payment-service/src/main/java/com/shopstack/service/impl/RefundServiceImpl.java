package com.shopstack.service.impl;

import com.stripe.exception.ApiConnectionException;
import com.stripe.exception.StripeException;
import com.shopstack.inbox.InboxEvent;
import com.shopstack.inbox.InboxEventRepository;
import com.shopstack.kafka.RefundResultProducer;
import com.shopstack.kafka.events.ReturnRefundRequestedEvent;
import com.shopstack.model.Payment;
import com.shopstack.model.Refund;
import com.shopstack.model.stripe.StripeRefundResult;
import com.shopstack.repository.PaymentRepository;
import com.shopstack.repository.RefundRepository;
import com.shopstack.service.RefundService;
import com.shopstack.service.StripePaymentService;
import com.shopstack.utils.Currency;
import com.shopstack.utils.PaymentStatus;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.net.SocketTimeoutException;

/**
 * Refund implementation.
 *
 * <p>The return id is unique in {@code refunds}, and the Stripe call uses
 * {@code return-refund-<id>} as its idempotency key. A redelivered Kafka event
 * therefore cannot issue a second refund, even if the first response was lost.
 * Ambiguous connection failures stay {@code PENDING} instead of being reported
 * as failures, because Stripe may already have accepted the refund.</p>
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class RefundServiceImpl implements RefundService {

    private final StripePaymentService stripePaymentService;
    private final PaymentRepository paymentRepository;
    private final RefundRepository refundRepository;
    private final RefundResultProducer resultProducer;
    private final InboxEventRepository inboxEventRepository;

    @Override
    @Transactional
    public void processRefund(ReturnRefundRequestedEvent event) {
        String eventId = event.eventId() != null
                ? event.eventId()
                : "refund-request:" + event.returnId();
        if (inboxEventRepository.existsById(eventId)) {
            log.info("Ignoring duplicate refund request event {}", eventId);
            return;
        }
        inboxEventRepository.saveAndFlush(new InboxEvent(eventId, "refund.requested"));

        Refund refund = refundRepository.findByReturnId(event.returnId()).orElse(null);
        if (refund != null && refund.getStatus() == PaymentStatus.SUCCEEDED) {
            log.info("Refund for return {} already succeeded", event.returnId());
            return;
        }

        Payment payment = paymentRepository
                .findFirstByOrderIdAndStatusOrderByIdDesc(event.orderId(), PaymentStatus.SUCCEEDED)
                .orElse(null);
        if (payment == null || payment.getStripePaymentId() == null) {
            markFailed(event, refund, "successful_payment_not_found");
            return;
        }

        String currency = event.currency() == null || event.currency().isBlank()
                ? Currency.EUR
                : event.currency();
        if (!currency.equalsIgnoreCase(payment.getCurrency())
                || event.amount() == null
                || payment.getAmount() == null
                || event.amount().compareTo(payment.getAmount()) > 0) {
            markFailed(event, refund, "refund_amount_mismatch");
            return;
        }

        if (refund == null) {
            refund = new Refund();
            refund.setReturnId(event.returnId());
            refund.setOrderId(event.orderId());
            refund.setPaymentId(payment.getPaymentId());
            refund.setAmount(event.amount());
            refund.setCurrency(currency);
        }
        refund.setStatus(PaymentStatus.PENDING);
        refund.setErrorMessage(null);
        refundRepository.saveAndFlush(refund);

        StripeRefundResult result;
        try {
            result = stripePaymentService.refund(
                    event.amount(), currency, payment.getStripePaymentId(),
                    event.idempotencyKey(), event.returnId());
        } catch (Exception exception) {
            if (isAmbiguous(exception)) {
                log.warn("Refund for return {} has an ambiguous Stripe outcome; keeping it PENDING",
                        event.returnId(), exception);
                return;
            }
            refund.setStatus(PaymentStatus.FAILED);
            refund.setErrorMessage(limit(exception.getMessage()));
            refundRepository.save(refund);
            resultProducer.send(event.returnId(), event.orderId(), PaymentStatus.FAILED,
                    refund.getErrorMessage());
            log.error("Refund for return {} failed", event.returnId(), exception);
            return;
        }

        PaymentStatus status = toPaymentStatus(result.getStatus());
        refund.setStripeRefundId(result.getRefundId());
        refund.setStatus(status);
        if (status == PaymentStatus.FAILED) {
            refund.setErrorMessage("stripe_refund_status:" + result.getStatus());
        }
        refundRepository.save(refund);

        if (status != PaymentStatus.PENDING) {
            resultProducer.send(event.returnId(), event.orderId(), status, refund.getErrorMessage());
        }
        log.info("Refund for return {} finished with status {}", event.returnId(), status);
    }

    private void markFailed(ReturnRefundRequestedEvent event, Refund existing, String reason) {
        Refund refund = existing;
        if (refund == null) {
            refund = new Refund();
            refund.setReturnId(event.returnId());
            refund.setOrderId(event.orderId());
            refund.setAmount(event.amount());
            refund.setCurrency(event.currency() == null ? Currency.EUR : event.currency());
        }
        refund.setStatus(PaymentStatus.FAILED);
        refund.setErrorMessage(reason);
        refundRepository.save(refund);
        resultProducer.send(event.returnId(), event.orderId(), PaymentStatus.FAILED, reason);
        log.error("Refund request for return {} rejected: {}", event.returnId(), reason);
    }

    /**
     * Connection errors and timeouts may happen after Stripe accepted the refund.
     */
    private boolean isAmbiguous(Throwable throwable) {
        for (Throwable current = throwable; current != null; current = current.getCause()) {
            if (current instanceof ApiConnectionException || current instanceof SocketTimeoutException) {
                return true;
            }
            if (current instanceof StripeException stripeException
                    && "lock_timeout".equals(stripeException.getCode())) {
                return true;
            }
        }
        return false;
    }

    private PaymentStatus toPaymentStatus(String stripeStatus) {
        if (stripeStatus == null) {
            return PaymentStatus.FAILED;
        }
        return switch (stripeStatus) {
            case "succeeded" -> PaymentStatus.SUCCEEDED;
            case "pending", "requires_action" -> PaymentStatus.PENDING;
            default -> PaymentStatus.FAILED;
        };
    }

    private String limit(String message) {
        if (message == null) {
            return "refund_failed";
        }
        return message.substring(0, Math.min(message.length(), 1000));
    }
}
