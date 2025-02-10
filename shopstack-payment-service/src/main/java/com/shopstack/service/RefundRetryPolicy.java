package com.shopstack.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.LocalDateTime;

/**
 * Backoff policy for refund reconciliation. The delay starts at
 * {@code app.refunds.reconcile.initial-delay} and doubles per attempt, capped at
 * {@code app.refunds.reconcile.max-delay}.
 */
@Component
public class RefundRetryPolicy {

    private final Duration initialDelay;
    private final Duration maxDelay;
    private final int maxAttempts;

    /**
     * Constructor.
     *
     * @param initialDelay first retry delay.
     * @param maxDelay     delay cap.
     * @param maxAttempts  number of Stripe calls before the refund is failed.
     */
    public RefundRetryPolicy(
            @Value("${app.refunds.reconcile.initial-delay:PT1M}") Duration initialDelay,
            @Value("${app.refunds.reconcile.max-delay:PT30M}") Duration maxDelay,
            @Value("${app.refunds.reconcile.max-attempts:8}") int maxAttempts) {
        this.initialDelay = initialDelay;
        this.maxDelay = maxDelay;
        this.maxAttempts = Math.max(1, maxAttempts);
    }

    /**
     * Computes the next retry instant for an attempt count.
     *
     * @param attempts attempts already made (0 before the first retry).
     * @param now      base instant.
     * @return next retry instant.
     */
    public LocalDateTime nextAttempt(int attempts, LocalDateTime now) {
        int exponent = Math.min(Math.max(attempts, 1) - 1, 20);
        Duration delay = initialDelay.multipliedBy(1L << exponent);
        if (delay.compareTo(maxDelay) > 0) {
            delay = maxDelay;
        }
        return now.plus(delay);
    }

    /**
     * Returns whether another Stripe attempt is allowed.
     *
     * @param attempts attempts already made.
     * @return true when the maximum has been reached.
     */
    public boolean exhausted(int attempts) {
        return attempts >= maxAttempts;
    }

    int getMaxAttempts() {
        return maxAttempts;
    }
}
