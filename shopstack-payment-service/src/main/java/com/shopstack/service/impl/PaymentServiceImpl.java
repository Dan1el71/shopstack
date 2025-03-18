package com.shopstack.service.impl;

import com.stripe.exception.ApiConnectionException;
import com.stripe.exception.StripeException;
import com.shopstack.kafka.PaymentResultProducer;
import com.shopstack.kafka.events.PaymentRequestedEvent;
import com.shopstack.inbox.InboxEvent;
import com.shopstack.inbox.InboxEventRepository;
import com.shopstack.model.Payment;
import com.shopstack.model.stripe.StripePaymentResult;
import com.shopstack.repository.PaymentRepository;
import com.shopstack.service.PaymentService;
import com.shopstack.service.StripePaymentService;
import com.shopstack.utils.Currency;
import com.shopstack.utils.PaymentStatus;
import lombok.AllArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.stereotype.Service;

import java.net.SocketTimeoutException;

/**
 * Payment service implementation.
 */
@Service
@AllArgsConstructor
@Slf4j
public class PaymentServiceImpl implements PaymentService {

    /**
     * Stripe payment service.
     */
    private final StripePaymentService stripeService;

    /**
     * Payment repository.
     */
    private final PaymentRepository paymentRepository;

    /**
     * Producer that produces Kafka payment result event.
     */
    private final PaymentResultProducer resultProducer;

    private final InboxEventRepository inboxEventRepository;

    /**
     * Processes the payment.
     *
     * @param event is the event from Kafka topic.
     */
    @Override
    @Transactional
    public void processPayment(PaymentRequestedEvent event) {
        String eventId = event.eventId() != null
            ? event.eventId()
            : "payment-request:" + event.paymentId();
        if (inboxEventRepository.existsById(eventId)) {
            log.info("Ignoring duplicate payment request event {}", eventId);
            return;
        }
        inboxEventRepository.saveAndFlush(new InboxEvent(eventId, "payment.requested"));

        if (paymentRepository.findByPaymentId(event.paymentId()).isPresent()) {
            log.info("Ignoring duplicate payment event for server payment ID {}", event.paymentId());
            return;
        }

        String currency = event.currency() == null || event.currency().isBlank()
                ? Currency.EUR
                : event.currency();

        StripePaymentResult result;
        try {
            result = stripeService.charge(
                event.amount(), currency, event.stripeToken(), event.idempotencyKey(),
                event.paymentId(), event.orderId()
            );
        } catch (Exception e) {
            if (isAmbiguous(e)) {
                // The request may have reached Stripe and the charge may have
                // succeeded; only the response was lost. Marking FAILED here
                // would make the later payment_intent.succeeded webhook a no-op
                // and leave a charged customer with a failed order. Keep the
                // payment PENDING and let the webhook close the state.
                log.warn("Payment for order with ID {} has an ambiguous outcome; "
                                + "keeping it PENDING for Stripe reconciliation.",
                        event.orderId(), e);
                paymentRepository.save(
                        new Payment(event.paymentId(), event.orderId(), null, event.amount(),
                                currency, PaymentStatus.PENDING)
                );
                return;
            }

            log.error("Payment for order with ID {} couldn't be made.", event.orderId(), e);
            paymentRepository.save(
                    new Payment(event.paymentId(), event.orderId(), null, event.amount(),
                            currency, PaymentStatus.FAILED)
            );
            resultProducer.sendFailed(event.orderId(), event.paymentId(), e.getMessage());
            return;
        }

        PaymentStatus status = toPaymentStatus(result.getStatus());
        paymentRepository.save(new Payment(
            event.paymentId(), event.orderId(), result.getPaymentIntentId(),
            event.amount(), currency, status
        ));

        switch (status) {
            case SUCCEEDED -> {
                resultProducer.sendSucceeded(event.orderId(), event.paymentId());
                log.info("Payment processed successfully for order with ID {} (server payment ID: {})",
                        event.orderId(), event.paymentId());
            }
            case FAILED -> {
                resultProducer.sendFailed(event.orderId(), event.paymentId(),
                        "stripe_status:" + result.getStatus());
                log.warn("Stripe rejected payment for order with ID {} with status {}",
                        event.orderId(), result.getStatus());
            }
            case PENDING -> log.info(
                    "Payment for order with ID {} is pending Stripe confirmation (status: {})",
                    event.orderId(), result.getStatus());
        }
    }

    /**
     * Returns whether a Stripe failure leaves the charge outcome unknown.
     *
     * <p>Connection errors and timeouts can happen after Stripe accepted the
     * request, so the only safe state is {@code PENDING}. A declined card or an
     * invalid request is a definitive failure and can be marked {@code FAILED}.</p>
     *
     * @param throwable exception thrown by the Stripe call.
     * @return true when the payment must wait for the webhook.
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

    /**
     * Maps a Stripe PaymentIntent status to the local payment status.
     *
     * <p>Only {@code succeeded} completes the payment. Statuses that can still be
     * completed by a later webhook stay {@code PENDING}; anything else is a failure.</p>
     *
     * @param stripeStatus status returned by Stripe.
     * @return the local payment status.
     */
    private PaymentStatus toPaymentStatus(String stripeStatus) {
        if (stripeStatus == null) {
            return PaymentStatus.FAILED;
        }

        return switch (stripeStatus) {
            case "succeeded" -> PaymentStatus.SUCCEEDED;
            case "processing", "requires_action", "requires_confirmation", "requires_capture" ->
                    PaymentStatus.PENDING;
            default -> PaymentStatus.FAILED;
        };
    }
}
