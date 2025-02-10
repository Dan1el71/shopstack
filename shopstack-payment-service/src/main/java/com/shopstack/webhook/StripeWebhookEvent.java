package com.shopstack.webhook;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Lob;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

/**
 * Audit/reconciliation row for every Stripe event that reaches the webhook.
 *
 * <p>An event that cannot be applied yet (unknown payment intent, amount or
 * currency mismatch, transient processing failure) stays recorded here with
 * its payload and attempt count. Stripe receives a retryable response and the
 * operations team can replay or inspect the row without losing the event.</p>
 */
@Getter
@Setter
@NoArgsConstructor
@Entity(name = "stripe_webhook_events")
@Table(name = "stripe_webhook_events")
public class StripeWebhookEvent {

    /**
     * Stripe event id. It is the natural idempotency key.
     */
    @Id
    @Column(name = "event_id", length = 255, nullable = false)
    private String eventId;

    /**
     * Stripe event type, for example payment_intent.succeeded.
     */
    @Column(name = "event_type", length = 255, nullable = false)
    private String eventType;

    /**
     * PaymentIntent id carried by the event.
     */
    @Column(name = "payment_intent_id", length = 255)
    private String paymentIntentId;

    /**
     * Last outcome produced by {@link com.shopstack.service.StripeWebhookService}.
     */
    @Column(nullable = false, length = 32)
    private String outcome;

    /**
     * Raw event payload, kept so a reconciliation job can replay it.
     */
    @Lob
    @Column(name = "payload")
    private String payload;

    /**
     * Detail for a mismatch or a failed attempt.
     */
    @Column(name = "error_message", length = 1024)
    private String errorMessage;

    /**
     * Number of deliveries observed for this event id.
     */
    @Column(nullable = false)
    private int attempts;

    /**
     * First delivery timestamp.
     */
    @Column(name = "received_at", nullable = false)
    private LocalDateTime receivedAt;

    /**
     * When the event reached a final processed state.
     */
    @Column(name = "processed_at")
    private LocalDateTime processedAt;

    /**
     * Creates a new reconciliation row.
     *
     * @param eventId         Stripe event id.
     * @param eventType       Stripe event type.
     * @param paymentIntentId payment intent id.
     * @param payload         raw event payload.
     */
    public StripeWebhookEvent(String eventId, String eventType, String paymentIntentId, String payload) {
        this.eventId = eventId;
        this.eventType = eventType;
        this.paymentIntentId = paymentIntentId;
        this.payload = payload;
        this.receivedAt = LocalDateTime.now();
        this.attempts = 1;
    }
}
