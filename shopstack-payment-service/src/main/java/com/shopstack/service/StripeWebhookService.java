package com.shopstack.service;

import com.shopstack.inbox.InboxEvent;
import com.shopstack.inbox.InboxEventRepository;
import com.shopstack.kafka.PaymentResultProducer;
import com.shopstack.model.Payment;
import com.shopstack.repository.PaymentRepository;
import com.shopstack.utils.Currency;
import com.shopstack.utils.PaymentStatus;
import com.shopstack.webhook.StripeWebhookEvent;
import com.shopstack.webhook.StripeWebhookEventRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Map;

/**
 * Applies Stripe payment events to the local payment record and notifies the
 * order service. Every Stripe event id is stored in the inbox, so a replay is a
 * no-op even after the payment reached a final state. The intent amount and
 * currency must match the order-backed payment before it can succeed.
 *
 * <p>Every delivery is also written to {@code stripe_webhook_events}. An event
 * that cannot be applied (unknown payment intent or mismatch) is persisted and
 * the controller returns a non-2xx response, so Stripe retries it and an
 * operator can reconcile it from the stored payload.</p>
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class StripeWebhookService {

    private final PaymentRepository paymentRepository;
    private final PaymentResultProducer paymentResultProducer;
    private final InboxEventRepository inboxEventRepository;
    private final StripeWebhookEventRepository webhookEventRepository;

    public enum Outcome {
        PROCESSED,
        DUPLICATE,
        UNKNOWN_PAYMENT,
        MISMATCH,
        IGNORED
    }

    /**
     * Handles a verified Stripe event.
     *
     * @param eventId         Stripe event id.
     * @param eventType       Stripe event type.
     * @param paymentIntentId payment intent id.
     * @param amountMinor     amount in the currency's minor unit.
     * @param currency        ISO currency from Stripe.
     * @param failureMessage  last payment error, when present.
     * @param metadata        PaymentIntent metadata, used to recover a local
     *                        payment whose Stripe response was lost.
     * @param payload         raw verified payload for reconciliation.
     * @return the outcome that the controller maps to an HTTP status.
     */
    @Transactional
    public Outcome handle(String eventId, String eventType, String paymentIntentId,
                          Long amountMinor, String currency, String failureMessage,
                          Map<String, String> metadata, String payload) {
        StripeWebhookEvent record = webhookEventRepository.findById(eventId).orElse(null);
        if (record != null && Outcome.PROCESSED.name().equals(record.getOutcome())) {
            log.info("Ignoring already processed Stripe event {}", eventId);
            return Outcome.DUPLICATE;
        }

        String inboxId = "stripe:" + eventId;
        if (inboxEventRepository.existsById(inboxId)) {
            log.info("Ignoring already processed Stripe event {}", eventId);
            record(eventId, eventType, paymentIntentId, payload, Outcome.DUPLICATE, null);
            return Outcome.DUPLICATE;
        }

        Payment payment = resolvePayment(paymentIntentId, metadata);
        if (payment == null) {
            // This is often a race: Stripe delivered the webhook before the
            // payment-service transaction that stores the PaymentIntent did
            // commit. Persist the event and let Stripe retry (503) instead of
            // acknowledging and losing it.
            log.warn("Stripe webhook for an unknown payment intent: {}", paymentIntentId);
            record(eventId, eventType, paymentIntentId, payload, Outcome.UNKNOWN_PAYMENT,
                    "payment intent not found");
            return Outcome.UNKNOWN_PAYMENT;
        }

        if (!matchesOrder(payment, amountMinor, currency)) {
            String detail = "expected " + payment.getAmount() + " " + payment.getCurrency()
                    + ", got " + amountMinor + " " + currency;
            log.error("Stripe event {} does not match payment {} ({})",
                    eventId, payment.getPaymentId(), detail);
            record(eventId, eventType, paymentIntentId, payload, Outcome.MISMATCH, detail);
            return Outcome.MISMATCH;
        }

        inboxEventRepository.saveAndFlush(new InboxEvent(inboxId, eventType));

        // A charge whose response was lost is stored as PENDING without an
        // intent id. The webhook is the first place where that id is known, so
        // attach it before applying the status.
        if (payment.getStripePaymentId() == null) {
            payment.setStripePaymentId(paymentIntentId);
            paymentRepository.save(payment);
        }

        if ("payment_intent.succeeded".equals(eventType)) {
            if (payment.getStatus() == PaymentStatus.SUCCEEDED) {
                log.info("Stripe webhook ignored, payment {} is already SUCCEEDED",
                        payment.getPaymentId());
                record(eventId, eventType, paymentIntentId, payload, Outcome.DUPLICATE, null);
                return Outcome.DUPLICATE;
            }
            // FAILED is not final for a charge: the synchronous call may have
            // timed out even though Stripe collected the money. The amount and
            // currency were already checked above, so this event is authoritative.
            payment.setStatus(PaymentStatus.SUCCEEDED);
            paymentRepository.save(payment);
            paymentResultProducer.sendSucceeded(payment.getOrderId(), payment.getPaymentId());
            record(eventId, eventType, paymentIntentId, payload, Outcome.PROCESSED, null);
            log.info("Payment {} marked as succeeded from Stripe webhook", payment.getPaymentId());
            return Outcome.PROCESSED;
        }

        if ("payment_intent.payment_failed".equals(eventType)) {
            if (payment.getStatus() == PaymentStatus.SUCCEEDED) {
                log.warn("Ignoring payment_intent.payment_failed for already succeeded payment {}",
                        payment.getPaymentId());
                record(eventId, eventType, paymentIntentId, payload, Outcome.IGNORED,
                        "payment already succeeded");
                return Outcome.IGNORED;
            }
            if (payment.getStatus() == PaymentStatus.FAILED) {
                log.info("Stripe webhook ignored, payment {} is already FAILED",
                        payment.getPaymentId());
                record(eventId, eventType, paymentIntentId, payload, Outcome.DUPLICATE, null);
                return Outcome.DUPLICATE;
            }
            payment.setStatus(PaymentStatus.FAILED);
            paymentRepository.save(payment);
            paymentResultProducer.sendFailed(payment.getOrderId(), payment.getPaymentId(),
                    failureMessage != null ? failureMessage : "Payment failed");
            record(eventId, eventType, paymentIntentId, payload, Outcome.PROCESSED, null);
            log.info("Payment {} marked as failed from Stripe webhook", payment.getPaymentId());
            return Outcome.PROCESSED;
        }

        record(eventId, eventType, paymentIntentId, payload, Outcome.IGNORED, null);
        return Outcome.IGNORED;
    }

    /**
     * Finds the local payment by intent id, falling back to the server payment
     * id carried in the PaymentIntent metadata.
     */
    private Payment resolvePayment(String paymentIntentId, Map<String, String> metadata) {
        Payment payment = paymentRepository.findByStripePaymentId(paymentIntentId).orElse(null);
        if (payment != null) {
            return payment;
        }
        if (metadata == null) {
            return null;
        }
        String rawPaymentId = metadata.get("paymentId");
        if (rawPaymentId == null || rawPaymentId.isBlank()) {
            return null;
        }
        try {
            Payment byId = paymentRepository.findByPaymentId(Long.valueOf(rawPaymentId)).orElse(null);
            if (byId == null) {
                return null;
            }
            if (byId.getStripePaymentId() == null
                    || paymentIntentId.equals(byId.getStripePaymentId())) {
                return byId;
            }
            log.warn("Payment {} is already linked to another Stripe intent", rawPaymentId);
            return null;
        } catch (NumberFormatException exception) {
            log.warn("Invalid paymentId in Stripe intent metadata: {}", rawPaymentId);
            return null;
        }
    }

    /**
     * Creates or updates the reconciliation row for this delivery. A duplicate
     * delivery increments the attempt counter so the log remains observable.
     */
    private void record(String eventId, String eventType, String paymentIntentId,
                        String payload, Outcome outcome, String errorMessage) {
        StripeWebhookEvent row = webhookEventRepository.findById(eventId).orElse(null);
        if (row == null) {
            row = new StripeWebhookEvent(eventId, eventType, paymentIntentId, payload);
        } else {
            row.setAttempts(row.getAttempts() + 1);
            row.setEventType(eventType);
            if (payload != null) {
                row.setPayload(payload);
            }
        }
        row.setOutcome(outcome.name());
        row.setErrorMessage(errorMessage);
        if (outcome == Outcome.PROCESSED) {
            row.setProcessedAt(LocalDateTime.now());
        }
        webhookEventRepository.save(row);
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
